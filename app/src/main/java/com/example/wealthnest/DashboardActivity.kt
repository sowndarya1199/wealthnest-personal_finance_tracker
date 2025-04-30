package com.example.wealthnest

import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth

class DashboardActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_dashboard)

        // Initialize Firebase Authentication
        auth = FirebaseAuth.getInstance()

        // Set up the Profile Icon dropdown menu
        val profileIcon: ImageView = findViewById(R.id.profile_icon)
        profileIcon.setOnClickListener { view ->
            showProfileMenu(view)
        }
    }

    private fun showProfileMenu(view: View) {
        // Create a popup menu
        val popupMenu = PopupMenu(this, view)
        val user = auth.currentUser
        val email = user?.email ?: "Unknown User"
        val username = email.substringBefore("@") // Extract username from email

        // Add menu items
        popupMenu.menu.add("Hi $username !")
        popupMenu.menu.add("Logout")

        // Set a click listener for menu items
        popupMenu.setOnMenuItemClickListener { menuItem: MenuItem ->
            when (menuItem.title) {
                "Logout" -> {
                    logout()
                    true
                }
                else -> false
            }
        }

        // Show the popup menu
        popupMenu.show()
    }

    private fun logout() {
        // Perform logout
        auth.signOut()
        Toast.makeText(this, "Logged out successfully!", Toast.LENGTH_SHORT).show()

        // Redirect to SignInActivity
        val intent = Intent(this, SignInActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }

    // Other activity navigation methods
    fun openDailyExpense(view: View) {
        val intent = Intent(this, DailyExpenseActivity::class.java)
        startActivity(intent)
    }

    fun openBudget(view: View) {
        val intent = Intent(this, BudgetActivity::class.java)
        startActivity(intent)
    }

    fun openBillReminders(view: View) {
        val intent = Intent(this, BillRemindersActivity::class.java)
        startActivity(intent)
    }

    fun openCharts(view: View) {
        val intent = Intent(this, ChartsActivity::class.java)
        startActivity(intent)
    }

    fun openSavings(view: View) {
        val intent = Intent(this, SavingsActivity::class.java)
        startActivity(intent)
    }
}
