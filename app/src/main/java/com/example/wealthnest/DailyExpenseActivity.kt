package com.example.wealthnest

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.speech.RecognizerIntent
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class DailyExpenseActivity : AppCompatActivity() {
    private lateinit var tvMonth: TextView
    private lateinit var tvTotalExpense: TextView
    private lateinit var btnPrevMonth: ImageView
    private lateinit var btnNextMonth: ImageView
    private lateinit var daysContainer: LinearLayout

    private val db = FirebaseFirestore.getInstance()
    private lateinit var firebaseAuth: FirebaseAuth
    private val calendar = Calendar.getInstance()
    private val REQUEST_CODE_SPEECH_INPUT = 100
    private var currentEditText: EditText? = null
    
    // Add class-level properties for category selection
    private var selectedCategory: String? = null
    private var selectedSubcategory: String? = null

    companion object {
        private const val CHANNEL_ID = "expense_reminder"
        private const val NOTIFICATION_ID = 1
        private const val ALARM_REQUEST_CODE = 123
        private const val NOTIFICATION_PERMISSION_CODE = 100
        private const val STORAGE_PERMISSION_CODE = 101
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_daily_expense)

        // Initialize back button click listener
        findViewById<ImageView>(R.id.btnBack).setOnClickListener {
            finish()
        }

        tvMonth = findViewById(R.id.tvMonth)
        btnPrevMonth = findViewById(R.id.btnPrevMonth)
        btnNextMonth = findViewById(R.id.btnNextMonth)
        daysContainer = findViewById(R.id.daysContainer)
        tvTotalExpense = findViewById(R.id.tvTotalExpense)

        firebaseAuth = FirebaseAuth.getInstance()

        updateMonth()
        generateDayEntries()

        btnPrevMonth.setOnClickListener {
            calendar.add(Calendar.MONTH, -1)
            updateMonth()
            generateDayEntries()
        }

        btnNextMonth.setOnClickListener {
            calendar.add(Calendar.MONTH, 1)
            updateMonth()
            generateDayEntries()
        }

        // Request notification permission for Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestNotificationPermission()
        } else {
            // Create notification channel and set up reminder for lower Android versions
            createNotificationChannel()
            setupDailyReminder()
        }

        // Add export button click listener
        findViewById<ImageView>(R.id.btnExportData)?.setOnClickListener {
            if (checkStoragePermission()) {
                exportExpenseDataToCSV()
            } else {
                requestStoragePermission()
            }
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                // Permission already granted, create channel and setup reminder
                createNotificationChannel()
                setupDailyReminder()
            } else {
                // Request permission
                requestPermissions(
                    arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                    NOTIFICATION_PERMISSION_CODE
                )
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            NOTIFICATION_PERMISSION_CODE -> {
                if (grantResults.isNotEmpty() && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    // Permission granted, create channel and setup reminder
                    createNotificationChannel()
                    setupDailyReminder()
                } else {
                    // Permission denied, show explanation dialog
                    showNotificationPermissionExplanation()
                }
            }
            STORAGE_PERMISSION_CODE -> {
                if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    exportExpenseDataToCSV()
                } else {
                    Toast.makeText(this, "Storage permission required to export data", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showNotificationPermissionExplanation() {
        AlertDialog.Builder(this)
            .setTitle("Notification Permission Required")
            .setMessage("To receive daily expense reminders, please enable notifications for this app in Settings.")
            .setPositiveButton("Open Settings") { _, _ ->
                // Open app settings
                val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                intent.data = android.net.Uri.fromParts("package", packageName, null)
                startActivity(intent)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun updateMonth() {
        val monthFormat = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
        tvMonth.text = monthFormat.format(calendar.time).uppercase(Locale.getDefault())
    }

    private fun generateDayEntries() {
        daysContainer.removeAllViews()
        val userId = firebaseAuth.currentUser?.uid ?: return
        val month = calendar.get(Calendar.MONTH) + 1
        val year = calendar.get(Calendar.YEAR)
        val daysInMonth = calendar.getActualMaximum(Calendar.DAY_OF_MONTH)

        // Get current date for comparison
        val currentCalendar = Calendar.getInstance()
        val currentYear = currentCalendar.get(Calendar.YEAR)
        val currentMonth = currentCalendar.get(Calendar.MONTH) + 1
        val currentDay = currentCalendar.get(Calendar.DAY_OF_MONTH)

        // Check if selected month is in future
        if (year > currentYear || (year == currentYear && month > currentMonth)) {
            AlertDialog.Builder(this)
                .setTitle("Future Date")
                .setMessage("You cannot add expenses for future months.")
                .setPositiveButton("OK") { _, _ ->
                    // Reset to current month
                    calendar.time = currentCalendar.time
                    updateMonth()
                    generateDayEntries()
                }
                .show()
            return
        }

        for (day in 1..daysInMonth) {
            val dayView = layoutInflater.inflate(R.layout.item_day_entry, daysContainer, false)

            val tvDay = dayView.findViewById<TextView>(R.id.tvDay)
            val etExpense = dayView.findViewById<EditText>(R.id.etExpense)
            val btnSave = dayView.findViewById<Button>(R.id.btnSave)
            val recyclerExpenseCategories = dayView.findViewById<RecyclerView>(R.id.recyclerExpenseCategories)
            val recyclerSubcategories = dayView.findViewById<RecyclerView>(R.id.recyclerSubcategories)
            val tvDayTotal = dayView.findViewById<TextView>(R.id.tvDayTotal)
            val btnVoiceInput = dayView.findViewById<ImageView>(R.id.btnVoiceInput)
            val customCategoryLayout = dayView.findViewById<LinearLayout>(R.id.customCategoryLayout)
            val editCustomCategory = dayView.findViewById<EditText>(R.id.editCustomCategory)

            tvDay.text = "DAY $day"

            // Disable input for future dates
            val isFutureDate = year > currentYear || 
                             (year == currentYear && month > currentMonth) ||
                             (year == currentYear && month == currentMonth && day > currentDay)

            etExpense.isEnabled = !isFutureDate
            btnSave.isEnabled = !isFutureDate
            recyclerExpenseCategories.isEnabled = !isFutureDate
            recyclerSubcategories.isEnabled = !isFutureDate
            btnVoiceInput.isEnabled = !isFutureDate
            editCustomCategory?.isEnabled = !isFutureDate

            if (isFutureDate) {
                tvDay.setTextColor(resources.getColor(android.R.color.darker_gray))
                tvDayTotal.setTextColor(resources.getColor(android.R.color.darker_gray))
                btnSave.alpha = 0.5f
            }

            // Setup Category RecyclerView
            val categories = resources.getStringArray(R.array.expense_categories).toList()
            recyclerExpenseCategories.layoutManager = LinearLayoutManager(this)
            val categoryAdapter = ExpenseCategoryAdapter(categories) { category ->
                this@DailyExpenseActivity.selectedCategory = category
                val categoryName = category.substringAfter(" ").lowercase()
                
                if (category.contains("Other")) {
                    customCategoryLayout.visibility = View.VISIBLE
                    recyclerSubcategories.visibility = View.GONE
                    this@DailyExpenseActivity.selectedSubcategory = null
                } else {
                    customCategoryLayout.visibility = View.GONE
                    recyclerSubcategories.visibility = View.VISIBLE
                    
                    // Get subcategories based on selected category
                    val subcategoryArrayId = resources.getIdentifier(
                        "subcategory_${categoryName.replace(" ", "_")}",
                        "array",
                        packageName
                    )
                    
                    if (subcategoryArrayId != 0) {
                        val subcategories = resources.getStringArray(subcategoryArrayId).toList()
                        recyclerSubcategories.layoutManager = LinearLayoutManager(this)
                        val subcategoryAdapter = SubcategoryAdapter(subcategories) { subcategory ->
                            this@DailyExpenseActivity.selectedSubcategory = subcategory
                        }
                        recyclerSubcategories.adapter = subcategoryAdapter
                    } else {
                        // If no subcategories found, hide the subcategory RecyclerView
                        recyclerSubcategories.visibility = View.GONE
                        this@DailyExpenseActivity.selectedSubcategory = null
                    }
                }
            }
            recyclerExpenseCategories.adapter = categoryAdapter

            // Initially hide both subcategories and custom category
            customCategoryLayout.visibility = View.GONE
            recyclerSubcategories.visibility = View.GONE

            btnSave.setOnClickListener {
                // Check for future date before proceeding
                if (isFutureDate) {
                    AlertDialog.Builder(this)
                        .setTitle("Future Date")
                        .setMessage("You cannot add expenses for future dates.")
                        .setPositiveButton("OK", null)
                        .show()
                    return@setOnClickListener
                }

                val expense = etExpense.text.toString().toDoubleOrNull() ?: 0.0
                val customCategory = editCustomCategory.text.toString().trim()

                if (expense <= 0) {
                    Toast.makeText(this, "Enter a valid amount", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }

                if (selectedCategory?.contains("Other") == true && customCategory.isEmpty()) {
                    Toast.makeText(this, "Please enter a custom category", Toast.LENGTH_SHORT).show()
                    editCustomCategory.requestFocus()
                    return@setOnClickListener
                }

                // Check if expense exceeds income
                checkIncomeAndProceed(expense) { canProceed ->
                    if (canProceed) {
                        val finalCategory = when {
                            selectedCategory?.contains("Other") == true && customCategory.isNotEmpty() -> customCategory
                            selectedSubcategory != null -> selectedSubcategory!!
                            selectedCategory != null -> selectedCategory!!.replace(Regex("[^\\p{L}\\s]"), "").trim()
                            else -> "Uncategorized"
                        }
                        saveOrUpdateExpense(day, expense, finalCategory, etExpense, tvDayTotal)
                    }
                }
            }

            btnVoiceInput.setOnClickListener {
                if (isFutureDate) {
                    AlertDialog.Builder(this)
                        .setTitle("Future Date")
                        .setMessage("You cannot add expenses for future dates.")
                        .setPositiveButton("OK", null)
                        .show()
                    return@setOnClickListener
                }
                currentEditText = etExpense
                startVoiceInput()
            }

            loadPreviousExpenses(year, month, day, tvDayTotal, etExpense, recyclerExpenseCategories, btnSave)
            daysContainer.addView(dayView)
        }

        calculateTotalExpense()
    }

    private fun checkIncomeAndProceed(newExpense: Double, callback: (Boolean) -> Unit) {
        val userId = firebaseAuth.currentUser?.uid ?: return
        val selectedMonth = calendar.get(Calendar.MONTH) + 1
        val selectedYear = calendar.get(Calendar.YEAR)

        // Get the monthly income from BudgetActivity
        db.collection("users").document(userId)
            .collection("budgetData")
            .document(getMonthName(selectedMonth))
            .get()
            .addOnSuccessListener { document ->
                val income = document.getDouble("Income") ?: 0.0

                // Get total expenses for the month
                db.collection("users").document(userId)
                    .collection("expenses")
                    .whereGreaterThanOrEqualTo("__name__", String.format("%04d-%02d-01", selectedYear, selectedMonth))
                    .whereLessThanOrEqualTo("__name__", String.format("%04d-%02d-31", selectedYear, selectedMonth))
                    .get()
                    .addOnSuccessListener { result ->
                        var totalExpense = 0.0
                        for (doc in result) {
                            val expenseMap = doc.data
                            for (expense in expenseMap.values) {
                                if (expense is Map<*, *>) {
                                    totalExpense += (expense["amount"] as? Double) ?: 0.0
                                }
                            }
                        }

                        // Check if new expense would exceed income
                        if (totalExpense + newExpense > income) {
                            AlertDialog.Builder(this)
                                .setTitle("Budget Warning")
                                .setMessage("This expense would exceed your monthly income of ₹${String.format("%.2f", income)}. Current total expenses: ₹${String.format("%.2f", totalExpense)}")
                                .setPositiveButton("OK") { _, _ -> callback(false) }
                                .show()
                        } else {
                            callback(true)
                        }
                    }
                    .addOnFailureListener {
                        Toast.makeText(this, "Failed to calculate total expenses", Toast.LENGTH_SHORT).show()
                        callback(false)
                    }
            }
            .addOnFailureListener {
                Toast.makeText(this, "Failed to get income data", Toast.LENGTH_SHORT).show()
                callback(false)
            }
    }

    private fun showEditExpenseDialog(
        expenseMap: Map<String, Map<String, Any>>,
        etExpense: EditText,
        recyclerExpenseCategories: RecyclerView,
        btnSave: Button
    ) {
        val categories = expenseMap.keys.toTypedArray()
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Select category to edit")

        builder.setItems(categories) { _, which ->
            val selectedCategory = categories[which]
            val amount = expenseMap[selectedCategory]?.get("amount") as? Double ?: 0.0

            etExpense.setText(amount.toString())
            btnSave.text = "Update"
            val adapter = recyclerExpenseCategories.adapter as ExpenseCategoryAdapter
            adapter.selectedCategory = selectedCategory
        }

        builder.show()
    }

    private fun loadPreviousExpenses(
        year: Int, month: Int, day: Int, tvExpenseDisplay: TextView,
        etExpense: EditText, recyclerExpenseCategories: RecyclerView, btnSave: Button
    ) {
        val userId = firebaseAuth.currentUser?.uid ?: return
        val date = String.format("%04d-%02d-%02d", year, month, day)
        val expenseRef = db.collection("users").document(userId).collection("expenses").document(date)

        expenseRef.get().addOnSuccessListener { snapshot ->
            try {
                if (snapshot.exists() && snapshot.data != null) {
                    val data = snapshot.data
                    if (data == null) {
                        resetUI(tvExpenseDisplay, etExpense, btnSave, recyclerExpenseCategories)
                        return@addOnSuccessListener
                    }

                    // Safely cast and filter out any null or invalid entries
                    val expenseMap = data.mapNotNull { entry ->
                        val value = entry.value as? Map<*, *>
                        if (value != null) {
                            entry.key to value.mapNotNull { (k, v) ->
                                k.toString() to v
                            }.toMap()
                        } else null
                    }.toMap()

                    if (expenseMap.isNotEmpty()) {
                        // Calculate total expense for the day (safely)
                        val totalExpense = expenseMap.values.sumOf { expenseData ->
                            (expenseData["amount"] as? Number)?.toDouble() ?: 0.0
                        }
                        
                        // Show total expense for the day
                        tvExpenseDisplay.text = "₹%.2f".format(totalExpense)
                        
                        // Get the last added expense for initial display (safely)
                        val lastExpense = expenseMap.entries.maxByOrNull { entry ->
                            (entry.value["timestamp"] as? Long) ?: 0L
                        }
                        
                        // Reset UI elements
                        btnSave.text = "Save"
                        etExpense.setText("")
                        recyclerExpenseCategories.adapter?.let { adapter ->
                            if (adapter is ExpenseCategoryAdapter) {
                                adapter.selectedCategory = null
                            }
                        }

                        // Setup click listener for expense breakdown
                        tvExpenseDisplay.setOnClickListener {
                            if (expenseMap.isNotEmpty()) {
                                showExpenseBreakdownDialog(expenseMap as Map<String, Map<String, Any>>, date)
                            }
                        }

                        // If we have a last expense, update the UI accordingly
                        lastExpense?.let { expense ->
                            val amount = expense.value["amount"] as? Double
                            val category = expense.value["mainCategory"] as? String
                            
                            amount?.let { etExpense.setText(it.toString()) }
                            
                            if (category != null && recyclerExpenseCategories.adapter is ExpenseCategoryAdapter) {
                                (recyclerExpenseCategories.adapter as ExpenseCategoryAdapter).selectedCategory = category
                                btnSave.text = "Update"
                            }
                        }
                    } else {
                        resetUI(tvExpenseDisplay, etExpense, btnSave, recyclerExpenseCategories)
                    }
                } else {
                    resetUI(tvExpenseDisplay, etExpense, btnSave, recyclerExpenseCategories)
                }
            } catch (e: Exception) {
                println("Debug - Error in loadPreviousExpenses: ${e.message}")
                e.printStackTrace()
                resetUI(tvExpenseDisplay, etExpense, btnSave, recyclerExpenseCategories)
            }
        }.addOnFailureListener { e ->
            println("Debug - Failed to load expenses: ${e.message}")
            e.printStackTrace()
            resetUI(tvExpenseDisplay, etExpense, btnSave, recyclerExpenseCategories)
            Toast.makeText(this, "Failed to load expenses", Toast.LENGTH_SHORT).show()
        }
    }

    private fun resetUI(
        tvExpenseDisplay: TextView,
        etExpense: EditText,
        btnSave: Button,
        recyclerExpenseCategories: RecyclerView
    ) {
        tvExpenseDisplay.text = "₹0.00"
        etExpense.setText("")
        btnSave.text = "Save"
        tvExpenseDisplay.setOnClickListener(null)
        recyclerExpenseCategories.adapter?.let { adapter ->
            if (adapter is ExpenseCategoryAdapter) {
                adapter.selectedCategory = null
            }
        }
    }

    private fun showExpenseBreakdownDialog(expenseMap: Map<String, Map<String, Any>>, date: String) {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Expense Breakdown")

        // Create a vertical LinearLayout to hold the expense items
        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.setPadding(40, 20, 40, 20)

        // Sort expenses by timestamp to show most recent first
        val sortedExpenses = expenseMap.entries.sortedByDescending { (it.value["timestamp"] as? Long) ?: 0L }

        println("Debug - Expense Breakdown Data:")
        for (expense in sortedExpenses) {
            val expenseData = expense.value
            println("Raw expense data: $expenseData")
            
            val mainCategory = expenseData["mainCategory"] as? String ?: ""
            val subcategory = expenseData["subcategory"] as? String
            val amount = expenseData["amount"] as? Double ?: 0.0

            println("Processed expense - Main Category: $mainCategory, Subcategory: $subcategory")

            // Format the display text
            val displayText = if (subcategory != null) {
                "$mainCategory($subcategory)"
            } else {
                mainCategory
            }

            // Create a horizontal layout for each expense
            val expenseLayout = LinearLayout(this)
            expenseLayout.orientation = LinearLayout.HORIZONTAL
            expenseLayout.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )

            // Create and configure the expense text view
            val textView = TextView(this)
            val icon = getCategoryIcon(mainCategory)
            println("Category: $mainCategory, Icon selected: $icon")
            textView.text = "$icon $displayText: ₹${String.format("%.2f", amount)}"
            textView.setPadding(20, 10, 20, 10)
            textView.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f)

            // Create edit button
            val editButton = ImageView(this)
            editButton.setImageResource(android.R.drawable.ic_menu_edit)
            editButton.setPadding(20, 10, 20, 10)
            editButton.setOnClickListener {
                showEditAmountDialog(expense.key, amount, date)
            }

            // Create delete button
            val deleteButton = ImageView(this)
            deleteButton.setImageResource(android.R.drawable.ic_menu_delete)
            deleteButton.setPadding(20, 10, 20, 10)
            deleteButton.setOnClickListener {
                deleteExpense(expense.key, date)
            }

            // Add views to the expense layout
            expenseLayout.addView(textView)
            expenseLayout.addView(editButton)
            expenseLayout.addView(deleteButton)

            // Add the expense layout to the main layout
            layout.addView(expenseLayout)
        }

        builder.setView(layout)
        builder.setPositiveButton("OK", null)
        builder.show()
    }

    private fun showEditAmountDialog(expenseId: String, currentAmount: Double, date: String) {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Edit Expense")

        val input = EditText(this)
        input.inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        input.setText(currentAmount.toString())
        builder.setView(input)

        builder.setPositiveButton("Save") { _, _ ->
            val newAmount = input.text.toString().toDoubleOrNull()
            if (newAmount != null && newAmount > 0) {
                updateExpenseAmount(expenseId, newAmount, date)
            } else {
                Toast.makeText(this, "Please enter a valid amount", Toast.LENGTH_SHORT).show()
            }
        }
        builder.setNegativeButton("Cancel", null)
        builder.show()
    }

    private fun updateExpenseAmount(expenseId: String, newAmount: Double, date: String) {
        val userId = firebaseAuth.currentUser?.uid ?: return

        // First get the current expense data
        db.collection("users").document(userId)
            .collection("expenses").document(date)
            .get()
            .addOnSuccessListener { document ->
                val expenseData = document.data?.get(expenseId) as? Map<*, *>
                if (expenseData != null) {
                    val mainCategory = expenseData["mainCategory"] as? String
                    val subcategory = expenseData["subcategory"] as? String
                    val oldAmount = (expenseData["amount"] as? Number)?.toDouble() ?: 0.0

                    // Create updated expense data
                    val updatedExpenseData = hashMapOf(
                        "amount" to newAmount,
                        "mainCategory" to (mainCategory ?: ""),
                        "subcategory" to subcategory,
                        "displayCategory" to if (subcategory != null) "$mainCategory($subcategory)" else mainCategory,
                        "timestamp" to System.currentTimeMillis(),
                        "year" to calendar.get(Calendar.YEAR),
                        "month" to (calendar.get(Calendar.MONTH) + 1),
                        "day" to date.split("-")[2].toInt()
                    )

                    // Update the expense
                    db.collection("users").document(userId)
                        .collection("expenses").document(date)
                        .update(expenseId, updatedExpenseData)
                        .addOnSuccessListener {
                            Toast.makeText(this, "Expense Updated!", Toast.LENGTH_SHORT).show()
                            
                            // Update the monthly category summary with the difference
                            if (mainCategory != null) {
                                val amountDifference = newAmount - oldAmount
                                updateMonthlyCategorySummary(
                                    userId,
                                    calendar.get(Calendar.YEAR),
                                    calendar.get(Calendar.MONTH) + 1,
                                    mainCategory,
                                    subcategory,
                                    amountDifference
                                )
                            }
                            
                            // Immediately refresh the UI
                            generateDayEntries()
                        }
                        .addOnFailureListener { e ->
                            Toast.makeText(this, "Failed to update expense: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                }
            }
    }

    private fun deleteExpense(expenseId: String, date: String) {
        val userId = firebaseAuth.currentUser?.uid ?: return

        // First get the expense data before deleting
        db.collection("users").document(userId)
            .collection("expenses").document(date)
            .get()
            .addOnSuccessListener { document ->
                val expenseData = document.data?.get(expenseId) as? Map<*, *>
                val mainCategory = expenseData?.get("mainCategory") as? String
                val subcategory = expenseData?.get("subcategory") as? String
                val amount = (expenseData?.get("amount") as? Number)?.toDouble() ?: 0.0

                // Delete the expense
                db.collection("users").document(userId)
                    .collection("expenses").document(date)
                    .update(mapOf(expenseId to null))
                    .addOnSuccessListener {
                        Toast.makeText(this, "Expense Deleted!", Toast.LENGTH_SHORT).show()
                        
                        // Update monthly category summary if needed
                        if (mainCategory != null) {
                            updateMonthlyCategorySummary(
                                userId,
                                calendar.get(Calendar.YEAR),
                                calendar.get(Calendar.MONTH) + 1,
                                mainCategory,
                                subcategory,
                                -amount  // Subtract the amount since we're deleting
                            )
                        }
                        
                        // Immediately refresh the UI
                        generateDayEntries()
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(this, "Failed to delete expense: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
            }
    }

    private fun getCategoryIcon(category: String): String {
        // Clean up the category string
        val cleanCategory = category.trim()
            .lowercase()
            .replace(Regex("\\(.*\\)"), "") // Remove anything in parentheses
            .trim()

        println("Debug - Getting icon for category: '$category', cleaned to: '$cleanCategory'")

        return when (cleanCategory) {
            "food" -> "🍔"
            "transport" -> "🚕"
            "entertainment" -> "🎭"
            "shopping" -> "🛍️"
            "medical" -> "🏥"
            "utilities" -> "💡"
            "rent" -> "🏠"
            "emi" -> "💳"
            "bonus" -> "💱"
            "academic fees" -> "📚"
            "electric bill" -> "🔌"
            "tv bill" -> "📺"
            "mobile recharge" -> "📱"
            "internet bill" -> "📡"
            "loan payments" -> "💹"
            "home maintenance" -> "🛠️"
            "gift" -> "🎁"
            else -> {
                println("Debug - No icon match found for: '$cleanCategory'")
                "🔹"
            }
        }
    }

    private fun saveOrUpdateExpense(
        day: Int, expense: Double, category: String, etExpense: EditText,
        tvExpenseDisplay: TextView
    ) {
        val userId = firebaseAuth.currentUser?.uid ?: return
        val month = calendar.get(Calendar.MONTH) + 1
        val year = calendar.get(Calendar.YEAR)
        val date = String.format("%04d-%02d-%02d", year, month, day)

        // Extract the main category from selectedCategory by removing the emoji
        val mainCategory = selectedCategory?.substringAfter(" ")?.trim() ?: category
        val subcategory = selectedSubcategory

        println("Debug - Category Info:")
        println("Selected Category: $selectedCategory")
        println("Main Category: $mainCategory")
        println("Subcategory: $subcategory")

        // Create a unique ID for this expense entry
        val expenseId = "${System.currentTimeMillis()}_${mainCategory}"

        val expenseData = hashMapOf(
            "amount" to expense,
            "mainCategory" to mainCategory,
            "subcategory" to subcategory,
            "displayCategory" to if (subcategory != null) "$mainCategory($subcategory)" else mainCategory,
            "timestamp" to System.currentTimeMillis(),
            "year" to year,
            "month" to month,
            "day" to day
        )

        println("Debug - Saving expense data: $expenseData")

        // Store in daily expenses
        db.collection("users").document(userId)
            .collection("expenses").document(date)
            .set(mapOf(expenseId to expenseData), SetOptions.merge())
            .addOnSuccessListener {
                // Also update the monthly category summary
                updateMonthlyCategorySummary(userId, year, month, mainCategory, subcategory, expense)
                Toast.makeText(this, "Expense Saved!", Toast.LENGTH_SHORT).show()
                generateDayEntries()
            }
    }

    private fun updateMonthlyCategorySummary(
        userId: String,
        year: Int,
        month: Int,
        mainCategory: String,
        subcategory: String?,
        amount: Double
    ) {
        val monthDoc = String.format("%04d_%02d", year, month)
        val categoryRef = db.collection("users").document(userId)
            .collection("categorySummary").document(monthDoc)

        categoryRef.get().addOnSuccessListener { document ->
            val currentMainTotal = document.getDouble("${mainCategory}_total") ?: 0.0
            val updates = mutableMapOf<String, Any>()
            
            // Update main category total
            updates["${mainCategory}_total"] = currentMainTotal + amount

            // Update subcategory total if exists
            if (subcategory != null) {
                val subcategoryKey = "${mainCategory}_${subcategory}"
                val currentSubTotal = document.getDouble(subcategoryKey) ?: 0.0
                updates[subcategoryKey] = currentSubTotal + amount
            }

            // Add metadata
            updates["year"] = year
            updates["month"] = month
            updates["lastUpdated"] = System.currentTimeMillis()

            categoryRef.set(updates, SetOptions.merge())
            .addOnSuccessListener {
                    // Refresh UI after category summary is updated
                generateDayEntries()
                }
            }
    }

    private fun calculateTotalExpense() {
        val userId = firebaseAuth.currentUser?.uid ?: return
        val selectedMonth = calendar.get(Calendar.MONTH) + 1
        val selectedYear = calendar.get(Calendar.YEAR)
        val monthStr = String.format("%04d-%02d", selectedYear, selectedMonth)

        db.collection("users").document(userId)
            .collection("expenses")
            .whereGreaterThanOrEqualTo("__name__", monthStr + "-01")
            .whereLessThanOrEqualTo("__name__", monthStr + "-31")
            .get()
            .addOnSuccessListener { result ->
                var totalExpense = 0.0
                for (document in result) {
                    val expenseMap = document.data
                    for (expense in expenseMap.values) {
                        if (expense is Map<*, *>) {
                            val amount = (expense["amount"] as? Double) ?: 0.0
                            totalExpense += amount
                        }
                    }
                }
                tvTotalExpense.text = "Total Expense for ${getMonthName(selectedMonth)}/$selectedYear: ₹${String.format("%.2f", totalExpense)}"
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Failed to calculate total expense: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun getMonthName(month: Int): String {
        return when (month) {
            1 -> "January"
            2 -> "February"
            3 -> "March"
            4 -> "April"
            5 -> "May"
            6 -> "June"
            7 -> "July"
            8 -> "August"
            9 -> "September"
            10 -> "October"
            11 -> "November"
            12 -> "December"
            else -> "Unknown"
            }
    }

    private fun startVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak the expense amount")

        try {
            startActivityForResult(intent, REQUEST_CODE_SPEECH_INPUT)
        } catch (e: Exception) {
            Toast.makeText(this, "Voice input not supported", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CODE_SPEECH_INPUT && resultCode == RESULT_OK && data != null) {
            val result = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            currentEditText?.setText(result?.get(0))
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Expense Reminder"
            val descriptionText = "Daily reminder to add expenses"
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                enableLights(true)
                lightColor = android.graphics.Color.RED
                enableVibration(true)
                vibrationPattern = longArrayOf(1000, 1000, 1000, 1000, 1000)
            }
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun setupDailyReminder() {
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(this, ExpenseReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            this,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Set alarm for 8 PM daily
        val calendar = Calendar.getInstance().apply {
            timeInMillis = System.currentTimeMillis()
            set(Calendar.HOUR_OF_DAY, 20) // 8 PM
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            
            // If it's already past 8 PM, set for next day
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_MONTH, 1)
            }
        }

        // Set repeating alarm
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(calendar.timeInMillis, pendingIntent),
                pendingIntent
            )
        } else {
            alarmManager.setRepeating(
                AlarmManager.RTC_WAKEUP,
                calendar.timeInMillis,
                AlarmManager.INTERVAL_DAY,
                pendingIntent
            )
        }
    }

    private fun exportExpenseDataToCSV() {
        val userId = firebaseAuth.currentUser?.uid ?: return
        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)

        // Create CSV header
        val csvHeader = "Date,Amount,Category\n"
        val csvData = StringBuilder()
        csvData.append(csvHeader)

        db.collection("users").document(userId)
            .collection("expenses")
            .whereGreaterThanOrEqualTo("__name__", "$year-01-01")
            .whereLessThanOrEqualTo("__name__", "$year-12-31")
            .get()
            .addOnSuccessListener { documents ->
                for (document in documents) {
                    val date = document.id // Format: YYYY-MM-DD
                    val expenses = document.data

                    expenses.forEach { (_, value) ->
                        if (value is Map<*, *>) {
                            val amount = (value["amount"] as? Number)?.toDouble() ?: 0.0
                            val mainCategory = value["mainCategory"] as? String ?: ""
                            
                            // Add row to CSV (without subcategory)
                            csvData.append("$date,$amount,$mainCategory\n")
                        }
                    }
                }

                // Save CSV file
                saveCSVFile(csvData.toString())
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Failed to export data: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun saveCSVFile(csvData: String) {
        try {
            val fileName = "expense_data_${System.currentTimeMillis()}.csv"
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
            
            startActivity(Intent.createChooser(shareIntent, "Share Expense Data"))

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
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestStoragePermission() {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE),
            STORAGE_PERMISSION_CODE
        )
    }

    class ExpenseReminderReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val db = FirebaseFirestore.getInstance()
            val auth = FirebaseAuth.getInstance()
            val userId = auth.currentUser?.uid ?: return

            // Get today's date
            val today = Calendar.getInstance()
            val date = String.format(
                "%04d-%02d-%02d",
                today.get(Calendar.YEAR),
                today.get(Calendar.MONTH) + 1,
                today.get(Calendar.DAY_OF_MONTH)
            )

            // Check if expenses exist for today
            db.collection("users").document(userId)
                .collection("expenses").document(date)
                .get()
                .addOnSuccessListener { document ->
                    if (!document.exists() || document.data.isNullOrEmpty()) {
                        // No expenses found for today, show notification
                        showExpenseReminder(context)
                    }
                }
        }

        private fun showExpenseReminder(context: Context) {
            val intent = Intent(context, DailyExpenseActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Daily Expense Reminder")
                .setContentText("Don't forget to add your expenses for today!")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setVibrate(longArrayOf(1000, 1000, 1000, 1000, 1000))
                .setLights(android.graphics.Color.RED, 3000, 3000)
                .setContentIntent(pendingIntent)

            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.notify(NOTIFICATION_ID, builder.build())
        }
    }
}