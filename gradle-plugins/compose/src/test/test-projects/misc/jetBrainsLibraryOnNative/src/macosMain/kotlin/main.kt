import androidx.compose.ui.unit.Constraints
import coil3.compose.ConstraintsSizeResolver

// Coil's code reads the fork's Constraints: ui-unit, by the name in Coil's klib.
fun main() {
    ConstraintsSizeResolver().setConstraints(Constraints(maxWidth = 100, maxHeight = 50))
    println("coil on the fork: ok")
}
