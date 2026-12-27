package lab.ember

import org.junit.Assert.assertEquals
import org.junit.Test

class VendingDemoTest {
    @Test fun unpaidAttemptLeavesMachineWaitingForApproval() {
        val result = DemoVendState.AwaitingPayment.dispense()
        assertEquals(DemoVendState.AwaitingPayment, result.state)
        assertEquals("Blocked · Payment approval required", result.message)
    }

    @Test fun approvalAllowsExactlyOneDispense() {
        val first = DemoVendState.Approved.dispense()
        assertEquals(DemoVendState.Dispensed, first.state)
        assertEquals("Dispensed · Approval used", first.message)

        val repeat = first.state.dispense()
        assertEquals(DemoVendState.Dispensed, repeat.state)
        assertEquals("Blocked · Approval already used", repeat.message)
    }
}
