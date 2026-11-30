- **The editions' contract has a binding for the Swift edition.** `editions.swift` says its
  selector (a SwiftPM package, or an Xcode project's scheme), build tools, sources, test
  libraries, fixture, masks, error names, arid rules and its way for every slot, and Swift's
  differences are recorded as entries naming it: S1 to S8 for its own, and Swift added to N13,
  N21, N31, N34, N100 and G38. mutastic-swift checks itself against it at a pin, as mutastic-rs
  does. The error case `allout` leaves out the Swift sample's test target too, and the tooling's
  test edition, which stood in for a third language, is now a fourth, Zig.
