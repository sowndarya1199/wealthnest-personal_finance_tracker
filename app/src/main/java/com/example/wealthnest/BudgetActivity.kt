package com.example.wealthnest

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.FieldValue
import android.util.Log
import android.text.InputType
import android.view.View
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.*
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.Manifest
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import android.os.Build
import java.io.File
import com.example.wealthnest.databinding.ActivityBudgetBinding
import javax.mail.*
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import java.util.Properties
import com.example.wealthnest.AnomalyDetectionManager

class BudgetActivity : AppCompatActivity() {
    private lateinit var binding: ActivityBudgetBinding
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var anomalyDetectionManager: AnomalyDetectionManager
    private var totalIncome: Double = 0.0
    private var totalExpense: Double = 0.0
    private var totalSavings: Double = 0.0
    private var selectedMonth: String = getCurrentMonth()

    private lateinit var textIncome: TextView
    private lateinit var textExpense: TextView
    private lateinit var textSavings: TextView
    private lateinit var tvMonth: TextView
    private lateinit var btnExportData: ImageView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBudgetBinding.inflate(layoutInflater)
        setContentView(binding.root)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()
        anomalyDetectionManager = AnomalyDetectionManager(this)

        textIncome = binding.textIncome
        textExpense = binding.textExpense
        textSavings = binding.textSavings
        tvMonth = binding.tvMonth
        btnExportData = binding.btnExportData

        findViewById<CardView>(R.id.cardIncome).setOnClickListener { openIncomeDialog() }
        findViewById<CardView>(R.id.cardExpense).setOnClickListener { openExpenseDialog() }
        findViewById<ImageView>(R.id.btnPrevMonth).setOnClickListener { prevMonth() }
        findViewById<ImageView>(R.id.btnNextMonth).setOnClickListener { nextMonth() }
        findViewById<CardView>(R.id.cardExpense).setOnLongClickListener {
            showExpenseDetailsDialog()
            true
        }

        // Initialize back button click listener
        findViewById<ImageView>(R.id.btnBack).setOnClickListener {
            finish()
        }

        // Initialize export button click listener
        btnExportData.setOnClickListener {
            if (checkStoragePermission()) {
                exportBudgetDataToCSV()
            } else {
                requestStoragePermission()
            }
        }

        updateMonthUI()
        loadBudgetData()
    }

    private fun prevMonth() {
        selectedMonth = getPreviousMonth(selectedMonth)
        updateMonthUI()
        loadBudgetData()
    }

    private fun nextMonth() {
        selectedMonth = getNextMonth(selectedMonth)
        updateMonthUI()
        loadBudgetData()
    }

    private fun updateMonthUI() {
        tvMonth.text = selectedMonth
    }

    private fun updateBudget(category: String? = null, expense: Double? = null) {
        totalSavings = totalIncome - totalExpense

        textIncome.text = formatCurrency(totalIncome)
        textExpense.text = formatCurrency(totalExpense)
        textSavings.text = formatCurrency(totalSavings)

        val userId = auth.currentUser?.uid ?: return

        val budgetData = hashMapOf(
            "Income" to totalIncome,
            "Expense" to totalExpense,
            "Savings" to totalSavings
        )

        val budgetRef = db.collection("users").document(userId)
            .collection("budgetData").document(selectedMonth)

        // First get current month's data
        budgetRef.get().addOnSuccessListener { currentDoc ->
            val expenseCategories = if (currentDoc.exists()) {
                (currentDoc.get("ExpenseCategories") as? List<Map<String, Any>> ?: emptyList()).toMutableList()
            } else {
                mutableListOf()
            }

            if (category != null && expense != null) {
                expenseCategories.add(mapOf("category" to category, "amount" to expense))
            }

            val updatedData = mapOf(
                "Income" to totalIncome,
                "Expense" to totalExpense,
                "Savings" to totalSavings,
                "ExpenseCategories" to expenseCategories
            )

            // Save the updated data
            budgetRef.set(updatedData, SetOptions.merge())
                .addOnSuccessListener {
                    if (category != null && expense != null) {
                        showToast("Expense category added successfully")
                    }

                    // Run anomaly detection and trigger email
//                    anomalyDetectionManager.detectAnomalies(totalIncome, totalExpense) { anomalies ->
//                        if (anomalies.isNotEmpty()) {
//                            anomalyDetectionManager.sendAnomalyEmail(this, anomalies)
//                        }
//                    }
                }

                .addOnFailureListener { exception ->
                    Log.e("Firestore", "Error updating budget: ${exception.message}")
                    showToast("Failed to update budget")
                }
        }
    }

    private fun showAlert(message: String) {
        AlertDialog.Builder(this)
            .setTitle("Budget Warning")
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun openExpenseDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_expense, null)
        val editExpenseAmount = dialogView.findViewById<EditText>(R.id.editExpenseAmount)
        val editCustomCategory = dialogView.findViewById<EditText>(R.id.editCustomCategory)
        val recyclerExpenseCategory = dialogView.findViewById<RecyclerView>(R.id.recyclerExpenseCategories)
        val customCategoryLayout = dialogView.findViewById<LinearLayout>(R.id.customCategoryLayout)

        // Fetch categories from resources
        val categories = resources.getStringArray(R.array.expense_categories).toList()

        var selectedCategory: String? = null

        // Setup Category RecyclerView
        recyclerExpenseCategory.layoutManager = LinearLayoutManager(this)
        val categoryAdapter = ExpenseCategoryAdapter(categories) { category ->
            selectedCategory = category

            if (category.contains("Other")) {
                customCategoryLayout.visibility = View.VISIBLE
            } else {
                customCategoryLayout.visibility = View.GONE
            }
        }
        recyclerExpenseCategory.adapter = categoryAdapter

        // Initially hide custom category
        customCategoryLayout.visibility = View.GONE

        AlertDialog.Builder(this)
            .setTitle("Add Expense")
            .setView(dialogView)
            .setPositiveButton("Save") { _, _ ->
                val inputExpense = editExpenseAmount.text.toString().toDoubleOrNull()
                val customCategory = editCustomCategory.text.toString().trim()

                if (inputExpense != null && inputExpense >= 0) {
                    if (totalExpense + inputExpense > totalIncome) {
                        showAlert("Expense exceeds available income! Adjust your budget.")
                    } else {
                        val finalCategory = when {
                            selectedCategory?.contains("Other") == true && customCategory.isNotEmpty() -> customCategory
                            else -> selectedCategory?.replace(Regex("[^\\p{L}\\s]"), "")?.trim() ?: "Uncategorized"
                        }

                        totalExpense += inputExpense
                        updateBudget(category = finalCategory, expense = inputExpense)
                    }
                } else {
                    showToast("Please enter a valid expense")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openIncomeDialog() {
        // Check if selected month is in future
        val currentCalendar = Calendar.getInstance()
        if (Calendar.getInstance().get(Calendar.YEAR) > currentCalendar.get(Calendar.YEAR) ||
            (Calendar.getInstance().get(Calendar.YEAR) == currentCalendar.get(Calendar.YEAR) &&
             Calendar.getInstance().get(Calendar.MONTH) > currentCalendar.get(Calendar.MONTH))) {

            AlertDialog.Builder(this)
                .setTitle("Future Month")
                .setMessage("You cannot set budget for future months.")
                .setPositiveButton("OK", null)
                .show()
            return
        }

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_income, null)
        val editIncome = dialogView.findViewById<EditText>(R.id.editIncome)

        AlertDialog.Builder(this)
            .setTitle("Enter Monthly Income")
            .setView(dialogView)
            .setPositiveButton("Save") { _, _ ->
                val inputIncome = editIncome.text.toString().toDoubleOrNull()
                if (inputIncome != null && inputIncome >= 0) {
                    if (inputIncome < totalExpense) {
                        showAlert("New income is less than total expenses! Adjust your budget.")
                    } else {
                        totalIncome = inputIncome
                        updateBudget()
                    }
                } else {
                    showToast("Please enter a valid income")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun loadBudgetData() {
        val userId = auth.currentUser?.uid ?: return
        db.collection("users").document(userId).collection("budgetData").document(selectedMonth)
            .get()
            .addOnSuccessListener { document ->
                if (document.exists()) {
                    totalIncome = document.getDouble("Income") ?: 0.0
                    totalExpense = document.getDouble("Expense") ?: 0.0
                    totalSavings = document.getDouble("Savings") ?: 0.0

                    // Load Expense Categories from array
                    val expenseCategories = document.get("ExpenseCategories") as? List<Map<String, Any>> ?: emptyList()
                    totalExpense = expenseCategories.sumByDouble { it["amount"] as? Double ?: 0.0 }
                } else {
                    totalIncome = 0.0
                    totalExpense = 0.0
                    totalSavings = 0.0
                }
                updateUI()
            }
            .addOnFailureListener { showToast("Failed to load budget data") }
    }

    private fun getCategoryIcon(category: String): String {
        return when (category) {
            "Food" -> "🍔"
            "Transport" -> "🚕"
            "Entertainment" -> "🎭"
            "Shopping" -> "🛍️"
            "Medical" -> "🏥"
            "Utilities" -> "💡"
            "Rent" -> "🏠"
            "EMI" -> "💳"
            "Bonus" -> "💱"
            "Academic Fees" -> "📚"
            "Electric Bill" -> "🔌"
            "TV Bill" -> "📺"
            "Mobile Recharge" -> "📱"
            "Internet Bill" -> "📡"
            "Loan Payments" -> "💹"
            "Home Maintenance" -> "🛠️"
            "Other" -> "🔹"
            else -> "❓"
        }
    }

    private fun showExpenseDetailsDialog() {
        val userId = auth.currentUser?.uid ?: return

        db.collection("users").document(userId).collection("budgetData").document(selectedMonth)
            .get()
            .addOnSuccessListener { document ->
                if (document.exists()) {
                    val expenseCategories = document.get("ExpenseCategories") as? List<Map<String, Any>> ?: emptyList()

                    if (expenseCategories.isEmpty()) {
                        showToast("No expenses allocated for this month.")
                        return@addOnSuccessListener
                    }

                    val builder = AlertDialog.Builder(this)
                    builder.setTitle("Expense Breakdown")

                    val layout = LinearLayout(this)
                    layout.orientation = LinearLayout.VERTICAL
                    layout.setPadding(40, 20, 40, 20)

                    for (expense in expenseCategories) {
                        val category = expense["category"] as? String ?: "Unknown"
                        val amount = expense["amount"] as? Double ?: 0.0

                        // Create a horizontal layout for each expense
                        val expenseLayout = LinearLayout(this)
                        expenseLayout.orientation = LinearLayout.HORIZONTAL

                        val textView = TextView(this)
                        textView.text = "${getCategoryIcon(category)} $category: ₹${String.format("%.2f", amount)}"
                        textView.setPadding(20, 10, 20, 10)
                        textView.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f)

                        // Edit Button
                        val editButton = ImageView(this)
                        editButton.setImageResource(android.R.drawable.ic_menu_edit)
                        editButton.setPadding(20, 10, 20, 10)
                        editButton.setOnClickListener {
                            openEditExpenseDialog(category, amount)
                        }

                        // Delete Button
                        val deleteButton = ImageView(this)
                        deleteButton.setImageResource(android.R.drawable.ic_menu_delete)
                        deleteButton.setPadding(20, 10, 20, 10)
                        deleteButton.setOnClickListener {
                            deleteExpense(category, amount)
                        }

                        // Add views to layout
                        expenseLayout.addView(textView)
                        expenseLayout.addView(editButton)
                        expenseLayout.addView(deleteButton)

                        layout.addView(expenseLayout)
                    }

                    builder.setView(layout)
                    builder.setPositiveButton("OK", null)
                    builder.show()
                } else {
                    showToast("No budget data found for this month.")
                }
            }
            .addOnFailureListener {
                showToast("Failed to fetch expense details.")
            }
    }

    private fun openEditExpenseDialog(category: String, oldAmount: Double) {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Edit Expense: $category")

        val input = EditText(this)
        input.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        input.setText(oldAmount.toString())

        builder.setView(input)
        builder.setPositiveButton("Save") { _, _ ->
            val newAmount = input.text.toString().toDoubleOrNull() ?: return@setPositiveButton
            val userId = auth.currentUser?.uid ?: return@setPositiveButton
            val userEmail = auth.currentUser?.email ?: return@setPositiveButton

            val docRef = db.collection("users").document(userId)
                .collection("budgetData").document(selectedMonth)

            docRef.get().addOnSuccessListener { document ->
                if (document.exists()) {
                    val expenseCategories = document.get("ExpenseCategories") as? MutableList<Map<String, Any>> ?: return@addOnSuccessListener

                    totalExpense = totalExpense - oldAmount + newAmount
                    totalSavings = totalIncome - totalExpense
                    updateUI()

                    val updatedExpenses = expenseCategories.map { exp ->
                        if (exp["category"] == category) {
                            exp.toMutableMap().apply { this["amount"] = newAmount }
                        } else exp
                    }

                    docRef.update(
                        "ExpenseCategories", updatedExpenses,
                        "Expense", totalExpense,
                        "Savings", totalSavings
                    ).addOnSuccessListener {
                        showExpenseDetailsDialog()
                        showToast("Expense updated successfully")
                    }
                }
            }
        }
        builder.setNegativeButton("Cancel", null)
        builder.show()
    }

    private fun deleteExpense(category: String, amount: Double) {
        val userId = auth.currentUser?.uid ?: return
        val docRef = db.collection("users").document(userId).collection("budgetData").document(selectedMonth)

        docRef.get().addOnSuccessListener { document ->
            if (document.exists()) {
                val expenseCategories = document.get("ExpenseCategories") as? MutableList<Map<String, Any>> ?: return@addOnSuccessListener

                // Subtract deleted expense before updating Firestore
                totalExpense -= amount
                totalSavings = totalIncome - totalExpense
                updateUI()  // Refresh UI immediately

                val updatedExpenses = expenseCategories.filterNot { it["category"] == category }

                docRef.update("ExpenseCategories", updatedExpenses, "Expense", totalExpense, "Savings", totalSavings)
                    .addOnSuccessListener {
                        showExpenseDetailsDialog() // Refresh UI
                        showToast("Expense deleted successfully")
                    }
            }
        }
    }

    private fun updateUI() {
        textIncome.text = formatCurrency(totalIncome)
        textExpense.text = formatCurrency(totalExpense)
        textSavings.text = formatCurrency(totalSavings)
    }

    private fun formatCurrency(value: Double): String {
        return "₹${String.format("%.2f", value)}"
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun getCurrentMonth(): String {
        val sdf = SimpleDateFormat("MMMM", Locale.getDefault())
        return sdf.format(Calendar.getInstance().time)
    }

    private fun getPreviousMonth(currentMonth: String): String {
        val months = arrayOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
        val currentIndex = months.indexOf(currentMonth)
        return if (currentIndex > 0) months[currentIndex - 1] else months[11]
    }

    private fun getNextMonth(currentMonth: String): String {
        val months = arrayOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
        val currentIndex = months.indexOf(currentMonth)
        return if (currentIndex < 11) months[currentIndex + 1] else months[0]
    }

    private fun updateMonth() {
        val monthFormat = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
        tvMonth.text = monthFormat.format(Calendar.getInstance().time)

        // Check if selected month is in future
        val currentCalendar = Calendar.getInstance()
        if (Calendar.getInstance().get(Calendar.YEAR) > currentCalendar.get(Calendar.YEAR) ||
            (Calendar.getInstance().get(Calendar.YEAR) == currentCalendar.get(Calendar.YEAR) &&
             Calendar.getInstance().get(Calendar.MONTH) > currentCalendar.get(Calendar.MONTH))) {

            AlertDialog.Builder(this)
                .setTitle("Future Month")
                .setMessage("You cannot set budget for future months.")
                .setPositiveButton("OK") { _, _ ->
                    // Reset to current month
                    Calendar.getInstance().time = currentCalendar.time
                    updateMonth()
                    loadBudgetData()
                }
                .show()
        }
    }

    private fun exportBudgetDataToCSV() {
        val userId = auth.currentUser?.uid ?: return
        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)

        // Create CSV header with all columns
        val csvHeader = "Month,Income,Total Expense,Savings,Category,Amount\n"
        val csvData = StringBuilder()
        csvData.append(csvHeader)

        // Get all months' budget data
        val months = listOf("January", "February", "March", "April", "May", "June",
                          "July", "August", "September", "October", "November", "December")

        var completedMonths = 0

        for (month in months) {
            db.collection("users").document(userId)
                .collection("budgetData")
                .document(month)
                .get()
                .addOnSuccessListener { document ->
                    if (document.exists()) {
                        val income = document.getDouble("Income") ?: 0.0
                        val totalExpense = document.getDouble("Expense") ?: 0.0
                        val savings = document.getDouble("Savings") ?: 0.0

                        // Get expense categories array
                        val expenseCategories = document.get("ExpenseCategories") as? List<Map<String, Any>> ?: emptyList()

                        if (expenseCategories.isEmpty()) {
                            // If no categories, just add the summary row
                            csvData.append("$month,$income,$totalExpense,$savings,,\n")
                        } else {
                            // First row with summary data
                            csvData.append("$month,$income,$totalExpense,$savings,,\n")

                            // Add category-wise data
                            expenseCategories.forEach { expense ->
                                val category = expense["category"] as? String ?: "Unknown"
                                val amount = expense["amount"] as? Double ?: 0.0
                                csvData.append("$month,,,,$category,$amount\n")
                            }
                        }
                    }

                    completedMonths++
                    if (completedMonths == months.size) {
                        // All months processed, save the file
                        saveCSVFile(csvData.toString())
                    }
                }
                .addOnFailureListener { e ->
                    Toast.makeText(this, "Failed to export data: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        }
    }

    private fun saveCSVFile(csvData: String) {
        try {
            val fileName = "budget_data_${System.currentTimeMillis()}.csv"
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val file = File(downloadsDir, fileName)

            file.writeText(csvData)

            // Show success message with file path
            Toast.makeText(this, "CSV file saved to Downloads/$fileName", Toast.LENGTH_LONG).show()

            // Share the file
            val uri = FileProvider.getUriForFile(
                this,
                "${packageName}.provider",
                file
            )

            val shareIntent = Intent().apply {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_STREAM, uri)
                type = "text/csv"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            startActivity(Intent.createChooser(shareIntent, "Share Budget Data"))

        } catch (e: Exception) {
            Toast.makeText(this, "Failed to save CSV file: ${e.message}", Toast.LENGTH_SHORT).show()
            e.printStackTrace()
        }
    }

    private fun checkStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            true // Android 10 and above don't need storage permission for Downloads folder
        } else {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestStoragePermission() {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
            STORAGE_PERMISSION_CODE
        )
    }

    companion object {
        private const val STORAGE_PERMISSION_CODE = 101
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            STORAGE_PERMISSION_CODE -> {
                if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    exportBudgetDataToCSV()
                } else {
                    Toast.makeText(this, "Storage permission required to export data", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
