package com.example.wealthnest

import android.graphics.Color
import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.components.Legend
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import com.github.mikephil.charting.formatter.ValueFormatter
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldPath
import java.util.*

class BudgetVsActualActivity : AppCompatActivity() {

    private lateinit var barChart: BarChart
    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    private var currentMonthIndex = Calendar.getInstance().get(Calendar.MONTH)
    private val months = arrayOf("January", "February", "March", "April", "May", "June", "July",
        "August", "September", "October", "November", "December")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_budget_vs_actual)

        barChart = findViewById(R.id.budgetVsActualBarChart)
        val monthText = findViewById<TextView>(R.id.tvMonth)
        val prevBtn = findViewById<ImageView>(R.id.btnPrevMonth)
        val nextBtn = findViewById<ImageView>(R.id.btnNextMonth)

        setupBarChartStyle()
        setupClickListeners()
        updateChartForMonth(months[currentMonthIndex])
        monthText.text = months[currentMonthIndex].uppercase()

        prevBtn.setOnClickListener {
            if (currentMonthIndex > 0) {
                currentMonthIndex--
                monthText.text = months[currentMonthIndex].uppercase()
                updateChartForMonth(months[currentMonthIndex])
            }
        }

        nextBtn.setOnClickListener {
            if (currentMonthIndex < 11) {
                currentMonthIndex++
                monthText.text = months[currentMonthIndex].uppercase()
                updateChartForMonth(months[currentMonthIndex])
            }
        }
    }

    private fun setupClickListeners() {
        findViewById<ImageView>(R.id.btnBack).setOnClickListener {
            onBackPressed()
        }
    }

    private fun setupBarChartStyle() {
        barChart.apply {
            description.isEnabled = false
            
            legend.apply {
                isEnabled = true
                textSize = 12f
                verticalAlignment = Legend.LegendVerticalAlignment.TOP
                horizontalAlignment = Legend.LegendHorizontalAlignment.RIGHT
                orientation = Legend.LegendOrientation.VERTICAL
                setDrawInside(false)
            }

            xAxis.apply {
                position = XAxis.XAxisPosition.BOTTOM
                granularity = 1f
                setCenterAxisLabels(true)
                textSize = 12f
                labelRotationAngle = 0f
            }

            axisLeft.apply {
                axisMinimum = 0f
                spaceTop = 15f
                textSize = 12f
                valueFormatter = object : ValueFormatter() {
                    override fun getFormattedValue(value: Float): String {
                        return "₹${value.toInt()}"
                    }
                }
            }

            axisRight.isEnabled = false
            setDrawGridBackground(false)
            setScaleEnabled(false)
            setPinchZoom(false)
            
            setFitBars(true)
            setExtraOffsets(10f, 10f, 10f, 10f)
        }
    }

    private fun updateChartForMonth(month: String) {
        val userId = auth.currentUser?.uid ?: return

        db.collection("users").document(userId)
            .collection("budgetData").document(month)
            .get()
            .addOnSuccessListener { document ->
                if (document.exists()) {
                    val budgetCategories = document.get("ExpenseCategories") as? List<Map<String, Any>> ?: emptyList()
                    val budgetMap = mutableMapOf<String, Float>()
                    for (entry in budgetCategories) {
                        val categoryRaw = entry["category"].toString()
                        val mainCategory = getMainCategory(categoryRaw)
                        val amount = (entry["amount"] as Number).toFloat()
                        budgetMap[mainCategory] = budgetMap.getOrDefault(mainCategory, 0f) + amount
                    }
                    fetchActualExpenses(userId, month, budgetMap)
                } else {
                    barChart.clear()
                    barChart.invalidate()
                }
            }
            .addOnFailureListener {
                barChart.clear()
                barChart.invalidate()
            }
    }

    private fun fetchActualExpenses(userId: String, month: String, budgetMap: Map<String, Float>) {
        val calendar = Calendar.getInstance()
        val currentYear = calendar.get(Calendar.YEAR)
        
        // Get month number from month name (1-based)
        val selectedMonthIndex = months.indexOf(month) + 1

        // Format date for the selected month
        val startDate = String.format("%04d-%02d-01", currentYear, selectedMonthIndex)
        val endDate = String.format("%04d-%02d-31", currentYear, selectedMonthIndex)

        db.collection("users").document(userId)
            .collection("expenses")
            .whereGreaterThanOrEqualTo(FieldPath.documentId(), startDate)
            .whereLessThanOrEqualTo(FieldPath.documentId(), endDate)
            .get()
            .addOnSuccessListener { documents ->
                val actualMap = mutableMapOf<String, Float>()

                for (doc in documents) {
                    val expenses = doc.data
                    for ((_, value) in expenses) {
                        if (value is Map<*, *>) {
                            val mainCategory = value["mainCategory"] as? String
                            val amount = (value["amount"] as? Number)?.toFloat()

                            if (mainCategory != null && amount != null) {
                                val previousAmount = actualMap.getOrDefault(mainCategory, 0f)
                                actualMap[mainCategory] = previousAmount + amount
                            }
                        }
                    }
                }

                setupBarChart(budgetMap, actualMap)
            }
            .addOnFailureListener {
                barChart.clear()
                barChart.invalidate()
            }
    }

    private fun getMainCategory(category: String): String {
        return if (category.contains("(")) {
            category.substringBefore("(").trim()
        } else {
            category
        }
    }

    private fun setupBarChart(budgetMap: Map<String, Float>, actualMap: Map<String, Float>) {
        val categories = (budgetMap.keys + actualMap.keys).toSet().toList()
        if (categories.isEmpty()) {
            barChart.clear()
            barChart.setNoDataText("No data available for this month")
            barChart.setNoDataTextColor(Color.BLACK)
            barChart.invalidate()
            return
        }

        val barEntriesBudget = ArrayList<BarEntry>()
        val barEntriesActual = ArrayList<BarEntry>()

        // Find maximum value for scaling
        var maxValue = 0f
        for (category in categories) {
            val budgetValue = budgetMap[category] ?: 0f
            val actualValue = actualMap[category] ?: 0f
            maxValue = maxOf(maxValue, budgetValue, actualValue)
        }

        for (i in categories.indices) {
            val budgetValue = budgetMap[categories[i]] ?: 0f
            val actualValue = actualMap[categories[i]] ?: 0f
            barEntriesBudget.add(BarEntry(i.toFloat(), budgetValue))
            barEntriesActual.add(BarEntry(i.toFloat(), actualValue))
        }

        val budgetSet = BarDataSet(barEntriesBudget, "Budget").apply {
            color = Color.rgb(76, 175, 80)
            valueTextSize = 12f
            valueTextColor = Color.BLACK
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String {
                    return if (value > 0) "₹${value.toInt()}" else ""
                }
            }
        }

        val actualSet = BarDataSet(barEntriesActual, "Actual").apply {
            color = Color.rgb(244, 67, 54)
            valueTextSize = 12f
            valueTextColor = Color.BLACK
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String {
                    return if (value > 0) "₹${value.toInt()}" else ""
                }
            }
        }

        val groupSpace = 0.3f
        val barSpace = 0.05f
        val barWidth = 0.3f

        val barData = BarData(budgetSet, actualSet).apply {
            this.barWidth = barWidth
        }

        barChart.apply {
            data = barData
            
            // Set Y-axis maximum with padding
            axisLeft.axisMaximum = maxValue * 1.2f
            
            xAxis.apply {
                valueFormatter = IndexAxisValueFormatter(categories)
                labelCount = categories.size
            }

            groupBars(0f, groupSpace, barSpace)
            animateY(1000)
            invalidate()
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressed()
        return true
    }
}
