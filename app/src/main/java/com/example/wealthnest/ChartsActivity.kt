package com.example.wealthnest

import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView

class ChartsActivity : AppCompatActivity() {
    private lateinit var expenseReportCard: CardView
    private lateinit var savingsReportCard: CardView
    private lateinit var budgetVsActualCard: CardView
    private lateinit var expenseCategorySplitCard: CardView
    private lateinit var cardcategoryandsub: CardView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_charts)

        // Initialize back button click listener
        findViewById<ImageView>(R.id.btnBack).setOnClickListener {
            finish()
        }

        initializeViews()
        setupClickListeners()
    }

    private fun initializeViews() {
        expenseCategorySplitCard = findViewById(R.id.cardPieChart)
        budgetVsActualCard = findViewById(R.id.cardBarChart)
        expenseReportCard = findViewById(R.id.cardLineChart)
        savingsReportCard = findViewById(R.id.cardSavingsReport)
        cardcategoryandsub = findViewById(R.id.cardcategoryandsub) // ✅ Add this
    }

    private fun setupClickListeners() {
        expenseCategorySplitCard.setOnClickListener {
            startActivity(Intent(this, ExpenseCategorySplitActivity::class.java))
        }

        budgetVsActualCard.setOnClickListener {
            startActivity(Intent(this, BudgetVsActualActivity::class.java))
        }

        expenseReportCard.setOnClickListener {
            startActivity(Intent(this, ExpenseTrendsActivity::class.java))
        }

        savingsReportCard.setOnClickListener {
            startActivity(Intent(this, SavingsTrendsActivity::class.java))
        }

        cardcategoryandsub.setOnClickListener {
            // ✅ Add this
            startActivity(Intent(this, subcategory_analysis_activity::class.java))
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
