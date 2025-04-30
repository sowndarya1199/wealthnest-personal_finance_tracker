package com.example.wealthnest

import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.example.wealthnest.databinding.ActivitySavingsBinding
import com.google.firebase.firestore.SetOptions
import android.widget.ImageView
import androidx.appcompat.app.AlertDialog
import java.util.*

class SavingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySavingsBinding
    private val firestore = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val currentUserId get() = auth.currentUser?.uid ?: ""
    private var totalSavings: Double = 0.0
    private var emergencyFund: Double = 0.0
    private var investmentFund: Double = 0.0
    private var totalGoalsAllocation: Double = 0.0
    private var remainingSavings: Double = 0.0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        binding = ActivitySavingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Set up back button
        binding.btnBack.setOnClickListener {
            onBackPressed()
        }

        auth.addAuthStateListener { firebaseAuth ->
            if (firebaseAuth.currentUser != null) {
                fetchFundValues()
                fetchTotalSavings()
                fetchSavingsGoals()
                listenForFundChanges() // Listen for real-time updates
            } else {
                Toast.makeText(this, "User not logged in", Toast.LENGTH_SHORT).show()
            }
        }

        setEmergencyFund()
        setInvestmentAmount()
        binding.btnAddGoal.setOnClickListener { openAddGoalDialog() }
    }

    private fun getCurrentMonth(): String {
        val calendar = Calendar.getInstance()
        return calendar.getDisplayName(Calendar.MONTH, Calendar.LONG, Locale.getDefault()) ?: "January"
    }

    private fun getNextMonth(): String {
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.MONTH, 1)
        return calendar.getDisplayName(Calendar.MONTH, Calendar.LONG, Locale.getDefault()) ?: "January"
    }

    private fun fetchTotalSavings() {
        val currentMonth = getCurrentMonth()
        val budgetRef = firestore.collection("users")
            .document(currentUserId)
            .collection("budgetData")
            .document(currentMonth)

        budgetRef.get().addOnSuccessListener { document ->
            totalSavings = document.getDouble("Savings") ?: 0.0
            updateRemainingSavings()
        }.addOnFailureListener { exception ->
            Toast.makeText(this, "Failed to fetch savings data: ${exception.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun addGoal(goalName: String, targetAmount: Double, monthlyAmount: Double) {
        val goalRef = firestore.collection("users")
            .document(currentUserId)
            .collection("savingsGoals")
            .document()

        val newGoal = SavingsGoal(goalRef.id, goalName, targetAmount, monthlyAmount)

        goalRef.set(newGoal)
            .addOnSuccessListener {
                totalGoalsAllocation += monthlyAmount
                updateRemainingSavings()
                createGoalIcon(newGoal)
            }
            .addOnFailureListener {
                Toast.makeText(this, "Failed to add savings goal", Toast.LENGTH_SHORT).show()
            }
    }

    private fun openAddGoalDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_add_goal, null)
        val inputGoalName = dialogView.findViewById<EditText>(R.id.inputGoalName)
        val inputTargetAmount = dialogView.findViewById<EditText>(R.id.inputTargetAmount)
        val inputMonthlyAmount = dialogView.findViewById<EditText>(R.id.inputMonthlyAmount)

        MaterialAlertDialogBuilder(this)
            .setTitle("Add Savings Goal")
            .setView(dialogView)
            .setPositiveButton("Add Goal") { _, _ ->
                val goalName = inputGoalName.text.toString().trim()
                val targetAmount = inputTargetAmount.text.toString().toDoubleOrNull() ?: 0.0
                val monthlyAmount = inputMonthlyAmount.text.toString().toDoubleOrNull() ?: 0.0

                if (goalName.isNotEmpty() && targetAmount > 0 && monthlyAmount > 0) {
                    addGoal(goalName, targetAmount, monthlyAmount)
                } else {
                    Toast.makeText(this, "Please enter valid details.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun createGoalIcon(goal: SavingsGoal) {
        val goalIcon = layoutInflater.inflate(R.layout.goal_item, binding.layoutGoals, false)
        val goalNameTextView = goalIcon.findViewById<TextView>(R.id.tvGoalName)
        goalNameTextView.text = goal.goalName

        goalIcon.setOnClickListener { showGoalDetailsDialog(goal) }
        goalIcon.setOnLongClickListener {
            showDeleteConfirmationDialog(goal)
            true // Returning true indicates the event is consumed
        }

        binding.layoutGoals.addView(goalIcon)
    }

    private fun showGoalDetailsDialog(goal: SavingsGoal) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_goals_details, null)
        val targetAmountTextView = dialogView.findViewById<TextView>(R.id.textTargetAmount)
        val monthlyContributionTextView = dialogView.findViewById<TextView>(R.id.textAddedAmount)
        val monthsToGoalTextView = dialogView.findViewById<TextView>(R.id.textMonthsToGoal)
        val progressBar = dialogView.findViewById<ProgressBar>(R.id.progressBar)
        val iconEditContribution = dialogView.findViewById<ImageView>(R.id.iconEditContribution)

        // Calculate initial months required
        val monthsRequired = calculateMonthsToGoal(goal.targetAmount, goal.amountAdded, goal.amountAdded)

        // Set initial values
        targetAmountTextView.text = "Target Amount: ₹${goal.targetAmount}"
        monthlyContributionTextView.text = "Monthly Contribution: ₹${goal.amountAdded}"
        monthsToGoalTextView.text = "Months to Reach Goal: ${if (monthsRequired == Int.MAX_VALUE) "N/A" else monthsRequired}"
        progressBar.progress = ((goal.amountAdded / goal.targetAmount) * 100).toInt()

        // Click listener for editing monthly contribution
        iconEditContribution.setOnClickListener {
            val inputField = EditText(this)
            inputField.inputType = InputType.TYPE_CLASS_NUMBER
            inputField.setText(goal.amountAdded.toString()) // Set current value

            AlertDialog.Builder(this)
                .setTitle("Edit Monthly Contribution")
                .setView(inputField)
                .setPositiveButton("Save") { _, _ ->
                    val newContribution = inputField.text.toString().toDoubleOrNull()
                    if (newContribution != null && newContribution > 0) {
                        // ✅ Update Firestore
                        updateGoalContribution(goal, newContribution)

                        // ✅ Update UI immediately
                        goal.amountAdded = newContribution
                        monthlyContributionTextView.text = "Monthly Contribution: ₹$newContribution"

                        val newMonthsToGoal = calculateMonthsToGoal(goal.targetAmount, totalSavings, newContribution)
                        monthsToGoalTextView.text = "Months to Reach Goal: ${if (newMonthsToGoal == Int.MAX_VALUE) "N/A" else newMonthsToGoal}"

                        val progress = ((totalSavings / goal.targetAmount) * 100).toInt()
                        progressBar.progress = progress
                    } else {
                        Toast.makeText(this, "Invalid Amount!", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(goal.goalName)
            .setView(dialogView)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun showEditContributionDialog(goal: SavingsGoal) {
        val input = EditText(this)
        input.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        input.setText(goal.amountAdded.toString())

        MaterialAlertDialogBuilder(this)
            .setTitle("Edit Monthly Contribution")
            .setMessage("Enter new monthly contribution amount:")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val newAmount = input.text.toString().toDoubleOrNull()
                if (newAmount != null && newAmount > 0) {
                    // ✅ Update Firestore and refresh UI
                    updateGoalContribution(goal, newAmount)
                } else {
                    Toast.makeText(this, "Please enter a valid amount.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun updateGoalContribution(goal: SavingsGoal, newAmount: Double) {
        val goalRef = firestore.collection("users")
            .document(currentUserId)
            .collection("savingsGoals")
            .document(goal.id)

        goalRef.update("amountAdded", newAmount)
            .addOnSuccessListener {
                Toast.makeText(this, "Updated Monthly Contribution!", Toast.LENGTH_SHORT).show()
                fetchSavingsGoals() // ✅ Refresh UI from Firestore after updating
            }
            .addOnFailureListener {
                Toast.makeText(this, "Failed to update contribution", Toast.LENGTH_SHORT).show()
            }
    }

    private fun saveRemainingForNextMonth(amount: Double) {
        val nextMonth = getNextMonth()
        val budgetRef = firestore.collection("users")
            .document(currentUserId)
            .collection("budgetData")
            .document(nextMonth)

        budgetRef.set(mapOf("Savings" to amount), SetOptions.merge())
    }

    private fun setEmergencyFund() {
        binding.cardEmergencyFund.setOnClickListener {
            showAmountDialog("Set Emergency Fund", "Enter the amount for Emergency Fund") { amount ->
                emergencyFund = amount
                saveFundAmount("EmergencyFund", amount)
            }
        }
    }

    private fun showAmountDialog(title: String, message: String, onAmountSet: (Double) -> Unit) {
        val input = EditText(this)
        input.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL

        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(message)
            .setView(input)
            .setPositiveButton("Set") { dialog, _ ->
                val amount = input.text.toString().toDoubleOrNull()
                if (amount != null) {
                    onAmountSet(amount)
                    updateUI() // Ensure UI updates after setting the amount
                    dialog.dismiss()
                } else {
                    Toast.makeText(this, "Please enter a valid amount.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun setInvestmentAmount() {
        binding.cardInvestments.setOnClickListener {
            showAmountDialog("Set Investment Amount", "Enter the amount for Investments") { amount ->
                investmentFund = amount
                saveFundAmount("InvestmentFund", amount)
            }
        }
    }

    private fun saveFundAmount(field: String, amount: Double) {
        val userRef = firestore.collection("users")
            .document(currentUserId)
            .collection("savings") // ✅ Store in savings subcollection
            .document(field) // EmergencyFund or InvestmentFund

        userRef.set(mapOf("amount" to amount), SetOptions.merge())
    }

    private fun fetchFundValues() {
        val savingsRef = firestore.collection("users")
            .document(currentUserId)
            .collection("savings") // ✅ Access savings subcollection

        // Fetch Emergency Fund
        savingsRef.document("EmergencyFund").get()
            .addOnSuccessListener { document ->
                emergencyFund = document.getDouble("amount") ?: 0.0
                updateUI() // ✅ Update UI after fetching
            }
            .addOnFailureListener { exception ->
                println("Error fetching Emergency Fund: ${exception.message}")
            }

        // Fetch Investments
        savingsRef.document("InvestmentFund").get()
            .addOnSuccessListener { document ->
                investmentFund = document.getDouble("amount") ?: 0.0
                updateUI()
            }
            .addOnFailureListener { exception ->
                println("Error fetching Investments: ${exception.message}")
            }
    }

    private fun listenForFundChanges() {
        val savingsRef = firestore.collection("users")
            .document(currentUserId)
            .collection("savings")

        savingsRef.addSnapshotListener { snapshots, error ->
            if (error != null) return@addSnapshotListener

            snapshots?.documents?.forEach { document ->
                when (document.id) {
                    "EmergencyFund" -> emergencyFund = document.getDouble("amount") ?: 0.0
                    "InvestmentFund" -> investmentFund = document.getDouble("amount") ?: 0.0
                }
            }
            updateUI()
        }
    }

    private fun updateRemainingSavings() {
        remainingSavings = totalSavings - (emergencyFund + investmentFund + totalGoalsAllocation)

        binding.textTotalSavings.text = "Total Savings: ₹$totalSavings"
        binding.textRemainingSavings.text = "Remaining Savings: ₹$remainingSavings"
        updateUI()

        saveRemainingForNextMonth(remainingSavings)
    }

    private fun showDeleteConfirmationDialog(goal: SavingsGoal) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete Goal")
            .setMessage("Are you sure you want to delete '${goal.goalName}'?")
            .setPositiveButton("Delete") { _, _ ->
                deleteGoal(goal)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteGoal(goal: SavingsGoal) {
        val goalRef = firestore.collection("users")
            .document(currentUserId)
            .collection("savingsGoals")
            .document(goal.id)

        goalRef.delete()
            .addOnSuccessListener {
                totalGoalsAllocation -= goal.amountAdded
                updateRemainingSavings()
                refreshGoalsUI()
                Toast.makeText(this, "Goal deleted successfully", Toast.LENGTH_SHORT).show()
            }
            .addOnFailureListener {
                Toast.makeText(this, "Failed to delete goal", Toast.LENGTH_SHORT).show()
            }
    }

    private fun calculateMonthsToGoal(targetAmount: Double, amountAdded: Double, monthlyAmount: Double): Int {
        return if (monthlyAmount > 0) {
            ((targetAmount - amountAdded) / monthlyAmount).toInt().coerceAtLeast(0) // Ensure it's not negative
        } else {
            Int.MAX_VALUE // If monthlyAmount is 0, goal cannot be reached
        }
    }

    private fun fetchSavingsGoals() {
        firestore.collection("users")
            .document(currentUserId)
            .collection("savingsGoals")
            .get()
            .addOnSuccessListener { result ->
                totalGoalsAllocation = 0.0
                binding.layoutGoals.removeAllViews() // ✅ Clear UI before adding new items

                for (document in result) {
                    val goal = document.toObject(SavingsGoal::class.java)
                    totalGoalsAllocation += goal.amountAdded
                    createGoalIcon(goal)
                }
                updateRemainingSavings()
            }
            .addOnFailureListener {
                Toast.makeText(this, "Failed to load savings goals", Toast.LENGTH_SHORT).show()
            }
    }

    private fun refreshGoalsUI() {
        binding.layoutGoals.removeAllViews()
        totalGoalsAllocation = 0.0
        fetchSavingsGoals()
    }

    private fun updateUI() {
        binding.textEmergencyFund.text = "Emergency Fund: ₹$emergencyFund"
        binding.textInvestments.text = "Investments: ₹$investmentFund"
    }
}

data class SavingsGoal(
    val id: String,
    val goalName: String,
    val targetAmount: Double,
    var amountAdded: Double // Change from val to var
) {
    constructor() : this("", "", 0.0, 0.0)
}


















