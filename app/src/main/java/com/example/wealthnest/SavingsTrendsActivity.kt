package com.example.wealthnest

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlin.math.pow

class SavingsTrendsActivity : AppCompatActivity() {
    private lateinit var savingsChart: LineChart
    private lateinit var predictionSummary: TextView
    private lateinit var db: FirebaseFirestore
    private lateinit var auth: FirebaseAuth

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_savings_trends)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "Savings Trends"

        // Initialize back button click listener
        findViewById<ImageView>(R.id.btnBack).setOnClickListener {
            finish()
        }

        initializeViews()
        setupChart()
        loadData()
    }

    private fun initializeViews() {
        savingsChart = findViewById(R.id.savingsChart)
        predictionSummary = findViewById(R.id.predictionSummary)
        db = FirebaseFirestore.getInstance()
        auth = FirebaseAuth.getInstance()
    }

    private fun setupChart() {
        savingsChart.apply {
            description.isEnabled = false
            setTouchEnabled(true)
            isDragEnabled = true
            setScaleEnabled(true)
            setPinchZoom(true)
            setDrawGridBackground(false)
            xAxis.position = XAxis.XAxisPosition.BOTTOM
            axisRight.isEnabled = false
        }
    }

    private fun loadData() {
        val userId = auth.currentUser?.uid ?: return
        val months = arrayOf("January", "February", "March", "April")
        val data = mutableListOf<Pair<Float, Float>>()
        var loadedMonths = 0
        var hasData = false

        for ((index, month) in months.withIndex()) {
            db.collection("users").document(userId)
                .collection("budgetData")
                .document(month)
                .get()
                .addOnSuccessListener { document ->
                    if (document.exists()) {
                        val savings = document.getDouble("Savings") ?: 0.0
                        if (savings > 0) {
                            hasData = true
                        }
                        data.add(Pair(index.toFloat(), savings.toFloat()))
                    } else {
                        data.add(Pair(index.toFloat(), 0f))
                    }
                    
                    loadedMonths++
                    
                    if (loadedMonths == months.size) {
                        data.sortBy { it.first }
                        if (hasData) {
                            updateSavingsChart(data)
                        } else {
                            showNoDataMessage()
                        }
                    }
                }
        }
    }

    private fun showNoDataMessage() {
        savingsChart.visibility = View.GONE
        predictionSummary.visibility = View.VISIBLE
        predictionSummary.text = "No savings data available. Please add some data in the Budget section first."
    }

    private fun updateSavingsChart(data: List<Pair<Float, Float>>) {
        val regression = calculateLinearRegression(data)
        
        val entries = data.map { Entry(it.first, it.second) }
        
        // Create prediction entries for next 3 months
        val predictions = (data.size until data.size + 3).map { month ->
            Entry(month.toFloat(), 
                  (regression.first * month + regression.second).toFloat())
        }

        val actualDataSet = LineDataSet(entries, "Actual Savings").apply {
            color = Color.GREEN
            setCircleColor(Color.GREEN)
            lineWidth = 2f
            circleRadius = 4f
            setDrawCircleHole(false)
        }

        val predictionSet = LineDataSet(predictions, "Predicted Savings").apply {
            color = Color.GREEN
            setCircleColor(Color.GREEN)
            enableDashedLine(10f, 5f, 0f)
            setDrawCircles(false)
            lineWidth = 2f
        }

        val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul")
        savingsChart.xAxis.valueFormatter = IndexAxisValueFormatter(months)
        savingsChart.data = LineData(actualDataSet, predictionSet)
        savingsChart.invalidate()

        updatePredictionSummary(regression)
    }

    private fun calculateLinearRegression(data: List<Pair<Float, Float>>): Pair<Double, Double> {
        val n = data.size
        if (n < 2) return Pair(0.0, 0.0)

        val sumX = data.sumOf { it.first.toDouble() }
        val sumY = data.sumOf { it.second.toDouble() }
        val sumXY = data.sumOf { (it.first * it.second).toDouble() }
        val sumXX = data.sumOf { it.first.pow(2).toDouble() }

        val slope = (n * sumXY - sumX * sumY) / (n * sumXX - sumX.pow(2))
        val intercept = (sumY - slope * sumX) / n

        return Pair(slope, intercept)
    }

    private fun updatePredictionSummary(regression: Pair<Double, Double>) {
        predictionSummary.visibility = View.VISIBLE
        
        val predictedSavings = regression.first * 6 + regression.second
        val trend = when {
            regression.first > 0 -> "increasing"
            regression.first < 0 -> "decreasing"
            else -> "stable"
        }

        val summaryText = StringBuilder()
        summaryText.append("Prediction Summary:\n\n")
        summaryText.append("Expected savings for July: ₹${String.format("%.2f", predictedSavings)}\n\n")
        summaryText.append("Your savings trend is $trend.")
        
        if (regression.first < 0) {
            summaryText.append("\nConsider reviewing your expenses to improve savings.")
        }

        predictionSummary.text = summaryText.toString()
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressed()
        return true
    }
} 