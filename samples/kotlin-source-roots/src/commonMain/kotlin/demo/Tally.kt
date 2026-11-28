package demo

/// A count of what's been added, at most a hundred.
class Tally {
    var total = 0
        private set

    fun add(amount: Int) {
        total = if (total + amount > 100) 100 else total + amount
    }
}
