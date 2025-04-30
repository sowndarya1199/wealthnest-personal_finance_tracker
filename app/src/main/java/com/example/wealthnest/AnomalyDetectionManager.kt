package com.example.wealthnest

import ai.onnxruntime.*
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.Manifest
import android.util.Log
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.*
import java.io.File
import java.io.FileOutputStream
import java.nio.FloatBuffer
import java.util.Calendar
import kotlin.math.pow
import kotlin.math.sqrt

data class CategoryReport(
    val category: String,
    val currentAmount: Float,
    val previousAverage: Float,
    val percentageChange: Float,
    val isAnomaly: Boolean
)

class AnomalyDetectionManager(private val context: Context) {
    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private val modelSessions = mutableMapOf<String, OrtSession>()
    private val ANOMALY_THRESHOLD = 0.5f
    private val MONTHS_TO_ANALYZE = 4

    init {
        initializeModels()
    }

    private fun initializeModels() {
        try {
            // List of categories and their corresponding model files
            val categories = listOf(
                "Food", "Transport", "Entertainment", "Shopping", "Medical",
                "Utilities", "Rent", "EMI", "Bonus", "Academic Fees",
                "Electric Bill", "TV Bill", "Mobile Recharge", "Internet Bill",
                "Loan Payments", "Home Maintenance", "Other"
            )

            // Copy and load models for each category
            categories.forEach { category ->
                val modelFileName = "anomaly_${category.lowercase()}.onnx"
                val modelFile = File(context.filesDir, modelFileName)

                if (!modelFile.exists()) {
                    context.assets.open(modelFileName).use { input ->
                        FileOutputStream(modelFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                }

                val env = OrtEnvironment.getEnvironment()
                modelSessions[category] = env.createSession(modelFile.absolutePath)
            }
        } catch (e: Exception) {
            Log.e("AnomalyDetection", "Error initializing models: ${e.message}")
        }
    }

    private fun exportAnomalyReportToTextFile() {
        if (checkStoragePermission()) {
            // Permission granted, proceed with exporting anomaly report
            generateAndSaveAnomalyReport()
        } else {
            // Request permission
            requestStoragePermission()
        }
    }
    fun analyzeBudget() {
        val userId = auth.currentUser?.uid ?: return
        val months = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
        val categoryMap = mutableMapOf<String, MutableList<Double>>() // Stores category -> list of amounts
        var completedMonths = 0

        for (month in months) {
            db.collection("users").document(userId)
                .collection("budgetData").document(month)
                .get()
                .addOnSuccessListener { document ->
                    if (document.exists()) {
                        val expenseCategories = document.get("ExpenseCategories") as? List<Map<String, Any>> ?: emptyList()
                        expenseCategories.forEach { item ->
                            val category = item["category"] as? String ?: "Unknown"
                            val amount = item["amount"] as? Double ?: 0.0
                            categoryMap.getOrPut(category) { mutableListOf() }.add(amount)
                        }
                    }
                    completedMonths++
                    if (completedMonths == months.size) {
                        // All months done, now process anomaly detection
                        val report = generateAnomalyReport(categoryMap)
                        saveTextFile(report)
                    }
                }
                .addOnFailureListener { e ->
                    Toast.makeText(context, "Failed to analyze budget: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        }
    }

    private fun generateAndSaveAnomalyReport() {
        val userId = auth.currentUser?.uid ?: return
        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)

        val months = listOf("January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December")

        val categoryMap = mutableMapOf<String, MutableList<Double>>()  // Stores category -> list of amounts
        var completedMonths = 0

        for (month in months) {
            db.collection("users").document(userId)
                .collection("budgetData").document(month)
                .get()
                .addOnSuccessListener { document ->
                    if (document.exists()) {
                        val expenseCategories = document.get("ExpenseCategories") as? List<Map<String, Any>> ?: emptyList()
                        expenseCategories.forEach { item ->
                            val category = item["category"] as? String ?: "Unknown"
                            val amount = item["amount"] as? Double ?: 0.0
                            categoryMap.getOrPut(category) { mutableListOf() }.add(amount)
                        }
                    }
                    completedMonths++
                    if (completedMonths == months.size) {
                        // All months done, now process anomaly detection
                        val report = generateAnomalyReport(categoryMap)
                        saveTextFile(report)
                    }
                }
                .addOnFailureListener { e ->
                    Toast.makeText(context, "Failed to save report: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        }
    }

    private fun generateAnomalyReport(categoryMap: Map<String, List<Double>>): String {
        val report = StringBuilder()
        for ((category, amounts) in categoryMap) {
            val detection = detectAnomalies(amounts)
            report.append("Category: $category\n")
            report.append("Amounts: $amounts\n")
            report.append("Anomaly Detection: $detection\n\n")
        }
        return report.toString()
    }

    // Simple anomaly logic (replace with ML if needed)
    private fun detectAnomalies(amounts: List<Double>): List<String> {
        return if (amounts.size < 3) {
            List(amounts.size) { "Not enough data" }
        } else {
            val mean = amounts.average()
            val stdDev = sqrt(amounts.map { (it - mean).pow(2) }.average())
            amounts.map {
                if (kotlin.math.abs(it - mean) > 2 * stdDev) "Anomaly" else "Normal"
            }
        }
    }

    private fun saveTextFile(data: String) {
        try {
            val fileName = "anomaly_report_${System.currentTimeMillis()}.txt"
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val file = File(downloadsDir, fileName)

            file.writeText(data)

            Toast.makeText(context, "Anomaly report saved to Downloads/$fileName", Toast.LENGTH_LONG).show()

            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
            val shareIntent = Intent().apply {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_STREAM, uri)
                type = "text/plain"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share Anomaly Report"))
        } catch (e: Exception) {
            Toast.makeText(context, "Failed to save report: ${e.message}", Toast.LENGTH_SHORT).show()
            e.printStackTrace()
        }
    }

    private fun checkStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            true // Android 10 and above don't need storage permission for Downloads folder
        } else {
            ContextCompat.checkSelfPermission(
                context, // Use 'context' here instead of 'this'
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestStoragePermission() {
        ActivityCompat.requestPermissions(
            context as Activity, // Cast 'context' to 'Activity' here
            arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
            STORAGE_PERMISSION_CODE
        )
    }

    companion object {
        private const val STORAGE_PERMISSION_CODE = 101
    }

    private fun calculateAverage(data: List<Float>): Float {
        return if (data.isNotEmpty()) data.average().toFloat() else 0f
    }
}
