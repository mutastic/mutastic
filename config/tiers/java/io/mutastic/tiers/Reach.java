package io.mutastic.tiers;

import com.tngtech.archunit.core.domain.AccessTarget.CodeUnitAccessTarget;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaConstructor;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/// The code a class can run, followed through mutastic's own code, to the first call [Banned]
/// names: what each method calls or refers to (a lambda's body is its method's), the static
/// initializer of each class it reaches, and, for a call that can land on an override, the
/// overrides in the classes the code reached so far creates (rapid type analysis). So a run that
/// can start a worker doesn't count as starting one unless the test's code makes the object that
/// would. An object of ours handed to the JDK or another library may be called back through any
/// method it has from their types. A test class handed to a JUnit launcher by its `Class` object
/// runs its tests. Calls into the JDK and other libraries aren't followed: only a direct call to a
/// banned one counts.
final class Reach {
  private final String ours;

  /// Follows code in packages under `ours`, `io.mutastic.` say.
  Reach(String ours) {
    this.ours = ours;
  }

  /// The shortest path from the class's code to a banned call: from its own methods first, so the
  /// path starts at the test that takes it, then from its nested classes' (a `@Nested` class's
  /// tests run too).
  Optional<String> pathFrom(JavaClass start, Collection<JavaClass> nested) {
    var walk = new Walk();
    walk.created(start, null);
    start.getCodeUnits().forEach(unit -> walk.reach(unit, null));
    var found = walk.run();
    if (found.isEmpty()) {
      nested.stream()
          .flatMap(type -> type.getCodeUnits().stream())
          .forEach(unit -> walk.reach(unit, null));
      found = walk.run();
    }
    return found;
  }

  /// Whether JUnit runs the class's code as tests: a method of it, or of a class nested in it, has
  /// one of JUnit's annotations (`@Test`, `@BeforeAll`, `@ParameterizedTest`...).
  static boolean runsAsTests(JavaClass type, Collection<JavaClass> nested) {
    return Stream.concat(Stream.of(type), nested.stream())
        .flatMap(each -> each.getMethods().stream())
        .flatMap(method -> method.getAnnotations().stream())
        .anyMatch(annotation -> annotation.getRawType().getName().startsWith("org.junit."));
  }

  /// One walk's state: what it reached and from where, and the classes that code creates.
  private final class Walk {
    private final Map<JavaCodeUnit, JavaCodeUnit> from = new HashMap<>();
    private final ArrayDeque<JavaCodeUnit> queue = new ArrayDeque<>();
    private final Set<JavaClass> created = new HashSet<>();
    private final List<Virtual> virtuals = new ArrayList<>();

    Optional<String> run() {
      while (!queue.isEmpty()) {
        var unit = queue.removeFirst();
        for (var access : accessesFrom(unit)) {
          var target = (CodeUnitAccessTarget) access.getTarget();
          var why = Banned.why(target);
          if (why.isPresent()) {
            return Optional.of(path(unit) + " -> " + name(target) + ": " + why.get());
          }
          follow(target, unit);
        }
        unit.getReferencedClassObjects().forEach(literal -> launched(literal.getRawType(), unit));
      }
      return Optional.empty();
    }

    void reach(JavaCodeUnit unit, JavaCodeUnit caller) {
      if (!from.containsKey(unit)) {
        from.put(unit, caller == null ? unit : caller);
        queue.addLast(unit);
      }
    }

    private void follow(CodeUnitAccessTarget target, JavaCodeUnit caller) {
      var owner = target.getOwner();
      if (!owner.getName().startsWith(ours)) {
        return;
      }
      owner.getStaticInitializer().ifPresent(initializer -> reach(initializer, caller));
      var resolved = target.resolveMember();
      resolved.ifPresent(unit -> reach(unit, caller));
      if (resolved.isPresent() && resolved.get() instanceof JavaConstructor) {
        created(owner, caller);
      } else if (resolved.isPresent() && overridable(resolved.get())) {
        var call = new Virtual((JavaMethod) resolved.get(), caller);
        virtuals.add(call);
        created.forEach(type -> dispatch(call, type));
      }
    }

    /// A test class the code names by its `Class` object: handed to a JUnit launcher, as some tests
    /// do with a fixture, its tests run here, so its code is reached. A class of ours that isn't a
    /// test, named to read its bytecode, say, runs nothing.
    private void launched(JavaClass type, JavaCodeUnit caller) {
      if (type.getName().startsWith(ours) && runsAsTests(type, List.of())) {
        created(type, caller);
        type.getCodeUnits().forEach(unit -> reach(unit, caller));
      }
    }

    /// A class the code creates: the calls made so far land on its overrides too.
    void created(JavaClass type, JavaCodeUnit caller) {
      if (created.add(type)) {
        virtuals.forEach(call -> dispatch(call, type));
        calledBack(type).forEach(unit -> reach(unit, caller == null ? unit : caller));
      }
    }

    private void dispatch(Virtual call, JavaClass type) {
      if (type.isAssignableTo(call.method().getOwner().getName())) {
        implementation(type, call.method()).ifPresent(unit -> reach(unit, call.caller()));
      }
    }

    private String path(JavaCodeUnit unit) {
      var steps = new ArrayDeque<String>();
      var step = unit;
      steps.addFirst(name(step));
      while (!from.get(step).equals(step)) {
        step = from.get(step);
        steps.addFirst(name(step));
      }
      return String.join(" -> ", steps);
    }
  }

  /// A call that may land on an override, and the code that makes it.
  private record Virtual(JavaMethod method, JavaCodeUnit caller) {}

  /// Every call and method or constructor reference the code makes.
  private static List<JavaAccess<?>> accessesFrom(JavaCodeUnit unit) {
    var accesses = new ArrayList<JavaAccess<?>>(unit.getCallsFromSelf());
    accesses.addAll(unit.getCodeUnitReferencesFromSelf());
    return accesses;
  }

  private static boolean overridable(JavaCodeUnit unit) {
    return unit instanceof JavaMethod
        && !unit.getModifiers().contains(JavaModifier.STATIC)
        && !unit.getModifiers().contains(JavaModifier.PRIVATE);
  }

  /// The method a call to `method` runs on an object of the type, its own or inherited.
  private static Optional<JavaMethod> implementation(JavaClass type, JavaMethod method) {
    return Stream.concat(type.getClassHierarchy().stream(), type.getAllRawInterfaces().stream())
        .flatMap(declarer -> declarer.getMethods().stream())
        .filter(other -> same(other, method.getName(), method.getRawParameterTypes()))
        .filter(other -> !other.getModifiers().contains(JavaModifier.ABSTRACT))
        .findFirst();
  }

  /// The type's methods that the JDK or another library may call: those it has from their types.
  private Set<JavaMethod> calledBack(JavaClass type) {
    var theirs =
        Stream.concat(type.getAllRawSuperclasses().stream(), type.getAllRawInterfaces().stream())
            .filter(supertype -> !supertype.getName().startsWith(ours))
            .flatMap(supertype -> supertype.getMethods().stream())
            .toList();
    return type.getMethods().stream()
        .filter(method -> fromObject(method) || overridesAny(method, theirs))
        .collect(Collectors.toSet());
  }

  private static boolean fromObject(JavaMethod method) {
    var name = method.getName();
    return name.equals("toString") || name.equals("equals") || name.equals("hashCode");
  }

  private static boolean overridesAny(JavaMethod method, List<JavaMethod> theirs) {
    return theirs.stream()
        .anyMatch(other -> same(other, method.getName(), method.getRawParameterTypes()));
  }

  private static boolean same(JavaMethod method, String name, List<JavaClass> parameters) {
    return method.getName().equals(name)
        && names(method.getRawParameterTypes()).equals(names(parameters));
  }

  private static List<String> names(List<JavaClass> types) {
    return types.stream().map(JavaClass::getName).toList();
  }

  private static String name(JavaCodeUnit unit) {
    return name(unit.getOwner(), unit.getName(), unit.getRawParameterTypes());
  }

  private static String name(CodeUnitAccessTarget target) {
    return name(target.getOwner(), target.getName(), target.getRawParameterTypes());
  }

  private static String name(JavaClass owner, String method, List<JavaClass> parameters) {
    var types = parameters.stream().map(JavaClass::getSimpleName).collect(Collectors.joining(", "));
    var type = owner.getName().substring(owner.getPackageName().length() + 1);
    return method.equals("<init>")
        ? "new " + type + "(" + types + ")"
        : type + "." + method + "(" + types + ")";
  }
}
