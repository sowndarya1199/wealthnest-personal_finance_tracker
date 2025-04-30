package com.example.wealthnest

import android.graphics.Color
import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.github.mikephil.charting.charts.PieChart
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.formatter.PercentFormatter
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.*

class ExpenseCategorySplitActivity : AppCompatActivity() {
    private lateinit var categoryPieChart: PieChart
    private lateinit var legendContainer: LinearLayout
    private lateinit var tvMonth: TextView
    private lateinit var btnPrevMonth: ImageView
    private lateinit var btnNextMonth: ImageView
    private lateinit var db: FirebaseFirestore
    private lateinit var auth: FirebaseAuth

    private val months = listOf("January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December")
    private var currentMonthIndex = Calendar.getInstance().get(Calendar.MONTH)
    private var selectedCategory: String? = null
    private var selectedSubcategory: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_expense_category_split)

        db = FirebaseFirestore.getInstance()
        auth = FirebaseAuth.getInstance()

        initializeViews()
        setupPieChart()
        setupClickListeners()
        updateMonth()
    }

    private fun initializeViews() {
        categoryPieChart = findViewById(R.id.categoryPieChart)
        legendContainer = findViewById(R.id.legendContainer)
        tvMonth = findViewById(R.id.tvMonth)
        btnPrevMonth = findViewById(R.id.btnPrevMonth)
        btnNextMonth = findViewById(R.id.btnNextMonth)
    }

    private fun setupPieChart() {
        categoryPieChart.apply {
            description.isEnabled = false
            isDrawHoleEnabled = true
            setHoleColor(Color.WHITE)
            setTransparentCircleAlpha(0)
            setDrawEntryLabels(false)
            setUsePercentValues(true)
            legend.isEnabled = false
            rotationAngle = 0f
            isRotationEnabled = true
            isHighlightPerTapEnabled = true
            animateY(1000)
            setHoleRadius(58f)
            setTransparentCircleRadius(61f)
        }
    }

    private fun setupClickListeners() {
        findViewById<ImageView>(R.id.btnBack).setOnClickListener {
            onBackPressed()
        }

        btnPrevMonth.setOnClickListener {
            if (currentMonthIndex > 0) {
                currentMonthIndex--
                updateMonth()
            }
        }

        btnNextMonth.setOnClickListener {
            if (currentMonthIndex < months.size - 1) {
                currentMonthIndex++
                updateMonth()
            }
        }
    }

    private fun updateMonth() {
        val selectedMonth = months[currentMonthIndex]
        tvMonth.text = selectedMonth.uppercase()
        loadDataForMonth(selectedMonth)
    }

    private fun loadDataForMonth(month: String) {
        val userId = auth.currentUser?.uid ?: return
        val docRef = db.collection("users").document(userId)
            .collection("budgetData").document(month)

        docRef.get().addOnSuccessListener { document ->
            if (document.exists()) {
                val categoryList = document["ExpenseCategories"] as? List<Map<String, Any>> ?: emptyList()
                val entries = mutableListOf<PieEntry>()
                val colors = mutableListOf<Int>()
                var totalAmount = 0f

                legendContainer.removeAllViews()

                for (item in categoryList) {
                    val category = item["category"] as? String ?: "Other"
                    val amount = (item["amount"] as? Number)?.toFloat() ?: 0f
                    if (amount > 0) {
                        entries.add(PieEntry(amount, category))
                        colors.add(getColorForCategory(category))
                        totalAmount += amount
                        addLegendItem(category, amount)
                    }
                }

                if (entries.isEmpty()) {
                    showNoDataMessage()
                    return@addOnSuccessListener
                }

                updatePieChartData(entries, colors, totalAmount)
            } else {
                showNoDataMessage()
            }
        }.addOnFailureListener {
            showNoDataMessage()
            Toast.makeText(this, "Failed to load data", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updatePieChartData(entries: List<PieEntry>, colors: List<Int>, totalAmount: Float) {
        val dataSet = PieDataSet(entries, "").apply {
            setColors(colors)
            valueTextSize = 14f
            valueTextColor = Color.WHITE
            valueFormatter = PercentFormatter(categoryPieChart)
        }

        categoryPieChart.apply {
            data = PieData(dataSet)
            centerText = "Total\n₹${String.format("%,.0f", totalAmount)}"
            setCenterTextSize(16f)
            invalidate()
        }
    }

    private fun showNoDataMessage() {
        categoryPieChart.clear()
        categoryPieChart.setNoDataText("No expense data available")
        categoryPieChart.setNoDataTextColor(Color.BLACK)
        categoryPieChart.invalidate()
        legendContainer.removeAllViews()
    }

    private fun addLegendItem(category: String, amount: Float) {
        val legendItem = TextView(this).apply {
            text = "$category - ₹${String.format("%,.0f", amount)}"
            textSize = 14f
            setTextColor(Color.parseColor("#212121"))
            setPadding(12, 12, 12, 12)
            setCompoundDrawablesWithIntrinsicBounds(
                createColorDrawable(getColorForCategory(category)),
                null, null, null
            )
            compoundDrawablePadding = 20
        }
        legendContainer.addView(legendItem)
    }

    private fun getColorForCategory(category: String): Int {
        return when (category.lowercase()) {
            "food" -> Color.rgb(255, 152, 0)
            "transport" -> Color.rgb(3, 169, 244)
            "entertainment" -> Color.rgb(156, 39, 176)
            "shopping" -> Color.rgb(233, 30, 99)
            "medical" -> Color.rgb(244, 67, 54)
            "utilities" -> Color.rgb(63, 81, 181)
            "rent" -> Color.rgb(0, 150, 136)
            "emi" -> Color.rgb(121, 85, 72)
            else -> Color.rgb(158, 158, 158)
        }
    }

    private fun createColorDrawable(color: Int): android.graphics.drawable.Drawable {
        return android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(color)
            setSize(40, 40)
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressed()
        return true
    }
}
