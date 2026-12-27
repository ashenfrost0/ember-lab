package lab.ember

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

internal enum class DemoVendState {
    AwaitingPayment, Approved, Dispensed;

    fun dispense() = when (this) {
        AwaitingPayment -> DemoVendResult(this, "Blocked · Payment approval required")
        Approved -> DemoVendResult(Dispensed, "Dispensed · Approval used")
        Dispensed -> DemoVendResult(this, "Blocked · Approval already used")
    }
}

internal data class DemoVendResult(val state: DemoVendState, val message: String)

@Composable
fun VendingDemo() {
    var state by rememberSaveable { mutableStateOf(DemoVendState.AwaitingPayment) }
    var message by rememberSaveable { mutableStateOf("Ready for a test attempt") }
    var showFaultExample by rememberSaveable { mutableStateOf(false) }

    Panel {
        Section("Offline simulation")
        Text("All controls and products on this screen are simulated.")
        Text("Demo item · Pretzels")
        Text(when (state) {
            DemoVendState.AwaitingPayment -> "Payment · Awaiting approval"
            DemoVendState.Approved -> "Payment · Approved for one dispense"
            DemoVendState.Dispensed -> "Pickup tray · One item"
        })
    }

    Panel {
        Section("Test controls")
        Action("Attempt dispense") {
            val result = state.dispense()
            state = result.state
            message = result.message
        }
        Action("Simulate payment approval", state == DemoVendState.AwaitingPayment) {
            state = DemoVendState.Approved
            message = "Test payment approved"
        }
        Action("Reset demo") {
            state = DemoVendState.AwaitingPayment
            message = "Ready for a test attempt"
        }
    }

    Panel {
        Section("Result")
        Text(message, color = if (message.startsWith("Blocked")) amber else mint)
    }

    Panel {
        Action(if (showFaultExample) "Hide faulty example" else "Show faulty example") {
            showFaultExample = !showFaultExample
        }
        if (showFaultExample) {
            Section("Scripted example")
            Text("0 approved payments · 1 item dispensed")
            Text("Control failure · Every dispense must consume one approval.")
        }
    }
}
