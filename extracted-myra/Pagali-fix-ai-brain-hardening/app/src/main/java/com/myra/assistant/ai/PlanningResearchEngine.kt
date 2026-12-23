package com.myra.assistant.ai

import java.util.Locale
import kotlin.math.ceil

/**
 * Deterministic business unit-economics calculator used by Gemini function calling.
 * It calculates only from user-supplied inputs; it never invents demand or sales data.
 */
object PlanningResearchEngine {
    data class Inputs(
        val startingBudgetInr: Double,
        val monthlyFixedCostsInr: Double,
        val unitPurchaseCostInr: Double,
        val unitSellingPriceInr: Double,
        val expectedMonthlyUnits: Long,
    )

    data class Result(
        val success: Boolean,
        val message: String,
    )

    fun validate(raw: Map<String, String>): String? {
        val budget = raw["starting_budget_inr"]?.toDoubleOrNull()
            ?: return "starting_budget_inr must be a valid number."
        val fixed = raw["monthly_fixed_costs_inr"]?.toDoubleOrNull()
            ?: return "monthly_fixed_costs_inr must be a valid number."
        val purchase = raw["unit_purchase_cost_inr"]?.toDoubleOrNull()
            ?: return "unit_purchase_cost_inr must be a valid number."
        val selling = raw["unit_selling_price_inr"]?.toDoubleOrNull()
            ?: return "unit_selling_price_inr must be a valid number."
        val units = raw["expected_monthly_units"]?.toLongOrNull()
            ?: return "expected_monthly_units must be a whole number."
        if (!budget.isFinite() || budget !in 1.0..1_000_000_000.0) return "Starting budget must be between ₹1 and ₹1,00,00,00,000."
        if (!fixed.isFinite() || fixed !in 0.0..100_000_000.0) return "Monthly fixed costs must be between ₹0 and ₹10,00,00,000."
        if (!purchase.isFinite() || purchase !in 0.01..100_000_000.0) return "Unit purchase cost must be greater than ₹0 and no more than ₹10,00,00,000."
        if (!selling.isFinite() || selling !in 0.01..100_000_000.0) return "Unit selling price must be greater than ₹0 and no more than ₹10,00,00,000."
        if (units !in 1L..10_000_000L) return "Expected monthly units must be a whole number from 1 to 1 crore."
        if (selling <= purchase) return "Selling price must be greater than purchase cost for this simple break-even model. If you expect a loss leader, calculate it separately."
        return null
    }

    fun analyze(raw: Map<String, String>): Result {
        val error = validate(raw)
        if (error != null) return Result(false, "हिसाब नहीं किया गया: $error")
        val input = Inputs(
            startingBudgetInr = raw.getValue("starting_budget_inr").toDouble(),
            monthlyFixedCostsInr = raw.getValue("monthly_fixed_costs_inr").toDouble(),
            unitPurchaseCostInr = raw.getValue("unit_purchase_cost_inr").toDouble(),
            unitSellingPriceInr = raw.getValue("unit_selling_price_inr").toDouble(),
            expectedMonthlyUnits = raw.getValue("expected_monthly_units").toLong(),
        )
        val contribution = input.unitSellingPriceInr - input.unitPurchaseCostInr
        val revenue = input.unitSellingPriceInr * input.expectedMonthlyUnits
        val stockCost = input.unitPurchaseCostInr * input.expectedMonthlyUnits
        val grossProfit = contribution * input.expectedMonthlyUnits
        val operatingProfit = grossProfit - input.monthlyFixedCostsInr
        val breakEvenUnits = ceil(input.monthlyFixedCostsInr / contribution).toLong()
        val workingCapital = stockCost + input.monthlyFixedCostsInr
        if (!revenue.isFinite() || !stockCost.isFinite() || !grossProfit.isFinite() ||
            !operatingProfit.isFinite() || !workingCapital.isFinite()
        ) return Result(false, "दिए गए आँकड़ों से सुरक्षित सीमा में हिसाब नहीं हो पाया। छोटे और सही आँकड़े दें।")

        val budgetGap = (workingCapital - input.startingBudgetInr).coerceAtLeast(0.0)
        val marginPercent = contribution / input.unitSellingPriceInr * 100.0
        val fmt: (Double) -> String = { "₹" + String.format(Locale.forLanguageTag("en-IN"), "%,.2f", it) }
        val status = when {
            operatingProfit > 0 -> "दिए गए अनुमान पर मासिक ऑपरेटिंग लाभ"
            operatingProfit < 0 -> "दिए गए अनुमान पर मासिक ऑपरेटिंग घाटा"
            else -> "दिए गए अनुमान पर मासिक ब्रेक-ईवन"
        }
        val message = buildString {
            append("व्यापार का गणितीय विश्लेषण (आपके दिए आँकड़ों पर)\n")
            append("प्रति यूनिट बिक्री मूल्य: ").append(fmt(input.unitSellingPriceInr)).append("\n")
            append("प्रति यूनिट खरीद लागत: ").append(fmt(input.unitPurchaseCostInr)).append("\n")
            append("प्रति यूनिट योगदान/मार्जिन: ").append(fmt(contribution))
                .append(" (बिक्री मूल्य का ").append(String.format(Locale.US, "%.1f", marginPercent)).append("%)\n")
            append("मासिक अनुमानित बिक्री: ").append(input.expectedMonthlyUnits).append(" यूनिट = ").append(fmt(revenue)).append("\n")
            append("मासिक माल खरीद लागत: ").append(fmt(stockCost)).append("\n")
            append("मासिक सकल लाभ: ").append(fmt(grossProfit)).append("\n")
            append("मासिक स्थायी खर्च: ").append(fmt(input.monthlyFixedCostsInr)).append("\n")
            append(status).append(": ").append(fmt(operatingProfit)).append("\n")
            append("स्थायी खर्च निकालने के लिए ब्रेक-ईवन बिक्री: ").append(breakEvenUnits).append(" यूनिट/माह\n")
            append("एक माह के अनुमानित स्टॉक + स्थायी खर्च की जरूरत: ").append(fmt(workingCapital)).append("\n")
            if (budgetGap > 0.0) append("दिए बजट से संभावित कमी: ").append(fmt(budgetGap)).append("\n")
            else append("दिए बजट में इस एक-माह के साधारण स्टॉक+स्थायी खर्च का अनुमान समा रहा है; अन्य शुरुआती खर्च अलग जाँचें।\n")
            append("\nसीमाएँ: यह गारंटीड बिक्री/मुनाफा नहीं है। बिक्री मात्रा आपका अनुमान है, बाजार से सत्यापित मांग नहीं। इस सरल मॉडल में GST/टैक्स, किराया जमा, लाइसेंस, डिलीवरी, खराब/बचा स्टॉक, छूट, भुगतान शुल्क, वेतन के अतिरिक्त खर्च, ब्याज और मौसमी बदलाव शामिल नहीं हैं। वास्तविक योजना से पहले इन्हें जोड़ें और मांग की रिसर्च करें।")
        }
        return Result(true, message)
    }
}
