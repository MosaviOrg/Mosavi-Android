package io.mosavi.android.sdk.util

import android.widget.EditText
import java.math.BigDecimal
import java.math.RoundingMode

object PriceUtils {

    /**
     * Checks whether a BigDecimal is below the given display precision (e.g. the smallest value when keeping n decimal places)
     *
     * @param value The value to check
     * @param precisionDigits Number of decimal places displayed (e.g. 6 means a display precision of 0.000001)
     * @return true if below the display precision, false if greater than or equal to it
     */
    fun isSmallerThanDisplayPrecision(value: BigDecimal, precisionDigits: Int): Boolean {
        val displayPrecision = BigDecimal("1").movePointLeft(precisionDigits)
        return value.abs() < displayPrecision
    }

    //    Compute the total amount
    fun calcTotalPrice(amount: String, gas: String): String {
        val scaleAmount = getScale(amount)
        val scaleGas = getScale(gas)
        val maxScale = maxOf(scaleAmount, scaleGas)

        return BigDecimal(amount)
            .add(BigDecimal(gas))
            .setScale(maxScale, RoundingMode.DOWN)
            .toPlainString()
    }

    fun priceStrToDouble(price: String): Double {
        return price.toDouble()
    }

    fun priceStrToBigDecimal(price: String): BigDecimal {
        return BigDecimal(price)
    }

    private fun getScale(number: String): Int {
        return if (number.contains(".")) {
            number.substringAfter(".").length
        } else {
            0
        }
    }

    fun formatInputAmount(amount: String, editText: EditText): String {
        if (amount.startsWith(".")) {
            val formatAmount = "0$amount"
            editText.setText(formatAmount)
            editText.setSelection(editText.text.length) // Keep the cursor at the end
            // Auto-correct .xx to 0.xx
            return formatAmount
        }
        return amount
    }
}