package com.myra.assistant.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanningResearchEngineTest {
    private val valid = mapOf(
        "starting_budget_inr" to "50000",
        "monthly_fixed_costs_inr" to "10000",
        "unit_purchase_cost_inr" to "50",
        "unit_selling_price_inr" to "80",
        "expected_monthly_units" to "500",
    )

    @Test fun calculatesContributionBreakEvenAndOperatingProfitFromSuppliedInputs() {
        val result = PlanningResearchEngine.analyze(valid)
        assertTrue(result.success)
        assertTrue(result.message.contains("₹15.00"))
        assertTrue(result.message.contains("₹40,000.00"))
        assertTrue(result.message.contains("₹5,000.00"))
        assertTrue(result.message.contains("334 यूनिट/माह"))
        assertTrue(result.message.contains("बिक्री मात्रा आपका अनुमान है"))
    }

    @Test fun rejectsSellingPriceAtOrBelowPurchaseCost() {
        val result = PlanningResearchEngine.analyze(valid + ("unit_selling_price_inr" to "50"))
        assertFalse(result.success)
        assertTrue(result.message.contains("Selling price must be greater"))
    }

    @Test fun rejectsMissingNonNumericAndUnboundedInputs() {
        assertFalse(PlanningResearchEngine.analyze(valid - "expected_monthly_units").success)
        assertFalse(PlanningResearchEngine.analyze(valid + ("expected_monthly_units" to "many")).success)
        assertFalse(PlanningResearchEngine.analyze(valid + ("starting_budget_inr" to "NaN")).success)
        assertFalse(PlanningResearchEngine.analyze(valid + ("expected_monthly_units" to "999999999999")).success)
    }

    @Test fun identifiesWorkingCapitalGapWithoutCallingItAProfitGuarantee() {
        val result = PlanningResearchEngine.analyze(valid + ("starting_budget_inr" to "1000"))
        assertTrue(result.success)
        assertTrue(result.message.contains("₹35,000.00"))
        assertTrue(result.message.contains("गारंटीड बिक्री/मुनाफा नहीं"))
    }
}
