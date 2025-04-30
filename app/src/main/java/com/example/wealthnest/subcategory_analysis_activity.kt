package com.example.wealthnest

import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.github.mikephil.charting.charts.PieChart
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.formatter.PercentFormatter
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.*
import android.widget.ImageView
import com.github.mikephil.charting.components.Legend
import com.google.firebase.firestore.FieldPath
import android.util.Log

class subcategory_analysis_activity : AppCompatActivity() {
    private lateinit var categoryRecycler: RecyclerView
    private lateinit var pieChart: PieChart
    private lateinit var db: FirebaseFirestore
    private lateinit var auth: FirebaseAuth
    private var selectedCategory: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_subcategory_analysis)

        initializeViews()
        setupPieChart()
        setupCategoryRecycler()
        setupClickListeners()
    }

    private fun initializeViews() {
        categoryRecycler = findViewById(R.id.categoryRecycler)
        pieChart = findViewById(R.id.pieChart)
        db = FirebaseFirestore.getInstance()
        auth = FirebaseAuth.getInstance()
    }

    private fun setupClickListeners() {
        findViewById<ImageView>(R.id.btnBack).setOnClickListener {
            onBackPressed()
        }
    }

    private fun setupPieChart() {
        pieChart.apply {
            description.isEnabled = false
            isDrawHoleEnabled = true
            setHoleColor(Color.WHITE)
            setTransparentCircleAlpha(0)
            setDrawEntryLabels(false)
            setUsePercentValues(true)
            legend.isEnabled = true
            legend.verticalAlignment = Legend.LegendVerticalAlignment.BOTTOM
            legend.horizontalAlignment = Legend.LegendHorizontalAlignment.CENTER
            legend.orientation = Legend.LegendOrientation.HORIZONTAL
            legend.setDrawInside(false)
            legend.textSize = 12f
            legend.xEntrySpace = 8f
            legend.yEntrySpace = 4f
            rotationAngle = 0f
            isRotationEnabled = true
            isHighlightPerTapEnabled = true
            animateY(1000)
            setHoleRadius(58f)
            setTransparentCircleRadius(61f)
            setEntryLabelColor(Color.BLACK)
            setEntryLabelTextSize(12f)
        }
    }

    private fun setupCategoryRecycler() {
        val categories = resources.getStringArray(R.array.expense_categories).toList()
        categoryRecycler.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        
        val adapter = ExpenseCategoryAdapter(categories) { category ->
            selectedCategory = category.substringAfter(" ").trim()
            loadSubcategoryData(selectedCategory!!)
        }
        categoryRecycler.adapter = adapter
    }

    private fun loadSubcategoryData(mainCategory: String) {
        val userId = auth.currentUser?.uid ?: return
        val calendar = Calendar.getInstance()
        val currentYear = calendar.get(Calendar.YEAR)
        val currentMonth = calendar.get(Calendar.MONTH) + 1

        // Create start and end date strings for the current month
        val startDate = String.format("%04d-%02d-01", currentYear, currentMonth)
        val endDate = String.format("%04d-%02d-31", currentYear, currentMonth)

        // For debugging
        Log.d("SubcategoryAnalysis", "Loading data for category: $mainCategory")

        db.collection("users").document(userId)
            .collection("expenses")
            .whereGreaterThanOrEqualTo(FieldPath.documentId(), startDate)
            .whereLessThanOrEqualTo(FieldPath.documentId(), endDate)
            .get()
            .addOnSuccessListener { querySnapshot ->
                val subcategoryMap = mutableMapOf<String, Float>()
                var totalAmount = 0f

                for (document in querySnapshot.documents) {
                    val expenses = document.data
                    if (expenses != null) {
                        for ((_, value) in expenses) {
                            if (value is Map<*, *>) {
                                val category = value["mainCategory"] as? String
                                val displayCategory = value["displayCategory"] as? String
                                val subcategory = value["subcategory"] as? String
                                val amount = (value["amount"] as? Number)?.toFloat()

                                // Log the values for debugging
                                Log.d("SubcategoryAnalysis", "Found expense: category=$category, displayCategory=$displayCategory, subcategory=$subcategory")

                                // Check if this expense belongs to the selected main category
                                if (category?.trim()?.equals(mainCategory.trim(), ignoreCase = true) == true && 
                                    subcategory != null && amount != null) {
                                    
                                    // Clean the subcategory name by removing emojis and trimming
                                    val cleanSubcategory = subcategory
                                        .replace(Regex("[^\\p{L}\\p{N}\\s/]"), "") // Keep letters, numbers, spaces, and forward slashes
                                        .trim()
                                    
                                    // Log the cleaned subcategory
                                    Log.d("SubcategoryAnalysis", "Adding amount $amount to subcategory: $cleanSubcategory")

                                    val currentAmount = subcategoryMap.getOrDefault(cleanSubcategory, 0f)
                                    subcategoryMap[cleanSubcategory] = currentAmount + amount
                                    totalAmount += amount
                                }
                            }
                        }
                    }
                }

                if (subcategoryMap.isEmpty()) {
                    Log.d("SubcategoryAnalysis", "No data found for category: $mainCategory")
                    showNoDataMessage()
                    return@addOnSuccessListener
                }

                // Log the final subcategory map
                Log.d("SubcategoryAnalysis", "Final subcategory map: $subcategoryMap")
                updatePieChartData(subcategoryMap, totalAmount)
            }
            .addOnFailureListener { e ->
                Log.e("SubcategoryAnalysis", "Error loading data", e)
                Toast.makeText(this, "Failed to load data: ${e.message}", Toast.LENGTH_SHORT).show()
                showNoDataMessage()
            }
    }

    private fun updatePieChartData(subcategoryMap: Map<String, Float>, totalAmount: Float) {
        val entries = mutableListOf<PieEntry>()
        val colors = mutableListOf<Int>()

        // Sort subcategories by amount in descending order
        val sortedSubcategories = subcategoryMap.entries.sortedByDescending { it.value }

        for ((subcategory, amount) in sortedSubcategories) {
            // Only add entries with non-zero amounts
            if (amount > 0) {
                // Format the subcategory name to be more readable
                val formattedSubcategory = subcategory
                    .split(" ")
                    .joinToString(" ") { word ->
                        word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
                    }
                entries.add(PieEntry(amount, formattedSubcategory))
                colors.add(getRandomColor())
            }
        }

        val dataSet = PieDataSet(entries, "").apply {
            setColors(colors)
            valueTextSize = 14f
            valueTextColor = Color.BLACK
            valueFormatter = PercentFormatter(pieChart)
            yValuePosition = PieDataSet.ValuePosition.OUTSIDE_SLICE
            xValuePosition = PieDataSet.ValuePosition.OUTSIDE_SLICE
            sliceSpace = 2f
            selectionShift = 5f
        }

        pieChart.apply {
            data = PieData(dataSet)
            centerText = "Total\n₹${String.format("%,.0f", totalAmount)}"
            setCenterTextSize(16f)
            setCenterTextColor(Color.BLACK)
            setCenterTextTypeface(android.graphics.Typeface.DEFAULT_BOLD)
            invalidate()
        }
    }

    private fun showNoDataMessage() {
        pieChart.clear()
        pieChart.setNoDataText("No expenses found for ${selectedCategory ?: ""} category")
        pieChart.setNoDataTextColor(Color.BLACK)
        pieChart.invalidate()
    }

    private fun getRandomColor(): Int {
        val colors = arrayOf(
            Color.rgb(255, 152, 0),  // Orange
            Color.rgb(3, 169, 244),   // Blue
            Color.rgb(156, 39, 176),  // Purple
            Color.rgb(233, 30, 99),   // Pink
            Color.rgb(244, 67, 54),   // Red
            Color.rgb(63, 81, 181),   // Indigo
            Color.rgb(0, 150, 136),   // Teal
            Color.rgb(121, 85, 72)    // Brown
        )
        return colors.random()
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressed()
        return true
    }
}