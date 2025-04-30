package com.example.wealthnest

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.*
import android.content.IntentFilter
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.*

class BillRemindersActivity : AppCompatActivity() {

    private lateinit var db: FirebaseFirestore
    private lateinit var reminderContainer: LinearLayout

    @SuppressLint("WrongViewCast")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        setContentView(R.layout.activity_bill_reminders)

        // Initialize back button click listener
        findViewById<ImageView>(R.id.btnBack).setOnClickListener {
            finish()
        }

        db = FirebaseFirestore.getInstance()
        reminderContainer = findViewById(R.id.reminderContainer)
        val btnAddReminder: Button = findViewById(R.id.btnAddReminder)

        btnAddReminder.setOnClickListener {
            openAddReminderDialog()
        }

        // Load reminders from Firebase when activity starts
        loadRemindersFromFirebase()

        // **Register BroadcastReceiver**
        val reminderReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val name = intent?.getStringExtra("name") ?: return
                disableReminderToggle(name)
            }
        }
        val filter = IntentFilter("com.example.wealthnest.REMINDER_TRIGGERED")
        registerReceiver(reminderReceiver, filter)
    }

    private fun disableReminderToggle(name: String) {
        for (i in 0 until reminderContainer.childCount) {
            val reminderView = reminderContainer.getChildAt(i)
            val tvReminderName: TextView = reminderView.findViewById(R.id.tvReminderName)
            val switchReminder: Switch = reminderView.findViewById(R.id.switchReminder)

            if (tvReminderName.text.toString() == name) {
                switchReminder.isChecked = false
                break
            }
        }
    }


    private fun openAddReminderDialog() {
        val dialog = AddReminderDialogFragment { name, date, time, repeatType ->
            saveReminderToFirebase(name, date, time, repeatType)
        }
        dialog.show(supportFragmentManager, "AddReminderDialog")
    }

    private fun saveReminderToFirebase(name: String, date: String, time: String, repeatType: String) {
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val reminder = mapOf(
            "name" to name,
            "date" to date,
            "time" to time,
            "repeatType" to repeatType,
            "enabled" to true // Default enabled when added
        )

        db.collection("users")
            .document(userId)
            .collection("reminders")
            .add(reminder)
            .addOnSuccessListener {
                Toast.makeText(this, "Reminder saved!", Toast.LENGTH_SHORT).show()
                loadRemindersFromFirebase()
            }
            .addOnFailureListener {
                Toast.makeText(this, "Failed to save reminder", Toast.LENGTH_SHORT).show()
            }
    }


    private fun loadRemindersFromFirebase() {
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return

        db.collection("users")
            .document(userId)
            .collection("reminders")
            .get()
            .addOnSuccessListener { documents ->
                reminderContainer.removeAllViews()
                for (document in documents) {
                    val name = document.getString("name") ?: ""
                    val date = document.getString("date") ?: ""
                    val time = document.getString("time") ?: ""
                    val repeatType = document.getString("repeatType") ?: ""
                    val enabled = document.getBoolean("enabled") ?: true // Default to true

                    addReminderCard(name, date, time, repeatType, enabled)
                }
            }
    }


    private fun deleteReminderFromFirebase(name: String) {
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        db.collection("users")
            .document(userId)
            .collection("reminders")
            .whereEqualTo("name", name)
            .get()
            .addOnSuccessListener { documents ->
                for (document in documents) {
                    db.collection("users")
                        .document(userId)
                        .collection("reminders")
                        .document(document.id)
                        .delete()
                        .addOnSuccessListener {
                            Toast.makeText(this, "Reminder deleted!", Toast.LENGTH_SHORT).show()
                            loadRemindersFromFirebase()
                        }
                        .addOnFailureListener {
                            Toast.makeText(this, "Failed to delete reminder", Toast.LENGTH_SHORT).show()
                        }
                }
            }
    }

    private fun addReminderCard(name: String, date: String, time: String, repeatType: String, enabled: Boolean) {
        val reminderView = layoutInflater.inflate(R.layout.reminder_card, null)

        val tvReminderName: TextView = reminderView.findViewById(R.id.tvReminderName)
        val tvReminderDateTime: TextView = reminderView.findViewById(R.id.tvReminderDateTime)
        val switchReminder: Switch = reminderView.findViewById(R.id.switchReminder)
        val ibDeleteReminder: ImageButton = reminderView.findViewById(R.id.ibDeleteReminder)
        val tvReminderStatus: TextView = reminderView.findViewById(R.id.tvReminderStatus)

        tvReminderName.text = name
        tvReminderDateTime.text = "$date $time"

        switchReminder.isChecked = enabled
        tvReminderStatus.text = if (enabled) "Enabled" else "Disabled"

        if (enabled) {
            setReminderNotification(name, date, time, repeatType)
        }

        switchReminder.setOnCheckedChangeListener { _, isChecked ->
            updateReminderStatus(name, isChecked)
            if (isChecked) {
                setReminderNotification(name, date, time, repeatType)
                tvReminderStatus.text = "Enabled"
            } else {
                cancelReminder(name)
                tvReminderStatus.text = "Disabled"
            }
        }

        ibDeleteReminder.setOnClickListener {
            deleteReminderFromFirebase(name)
        }

        reminderContainer.addView(reminderView)
    }
    private fun updateReminderStatus(name: String, isEnabled: Boolean) {
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return

        db.collection("users")
            .document(userId)
            .collection("reminders")
            .whereEqualTo("name", name)
            .get()
            .addOnSuccessListener { documents ->
                for (document in documents) {
                    db.collection("users")
                        .document(userId)
                        .collection("reminders")
                        .document(document.id)
                        .update("enabled", isEnabled)
                        .addOnFailureListener {
                            Toast.makeText(this, "Failed to update reminder status", Toast.LENGTH_SHORT).show()
                        }
                }
            }
    }


    private fun cancelReminder(name: String) {
        val intent = Intent(this, ReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(pendingIntent)

        Toast.makeText(this, "Reminder Disabled", Toast.LENGTH_SHORT).show()
    }



    private fun setReminderNotification(name: String, date: String, time: String, repeatType: String) {
        val calendar = Calendar.getInstance()

        try {
            val (day, month, year) = date.split("/").map { it.toInt() }
            val (hour, minute) = time.split(":").map { it.toInt() }
            calendar.set(year, month - 1, day, hour, minute, 0)
            calendar.set(Calendar.SECOND, 0) // Ensure seconds are set to 0
        } catch (e: Exception) {
            Toast.makeText(this, "Invalid date or time format", Toast.LENGTH_SHORT).show()
            return
        }

        // Log calendar times for debugging
        val currentTime = Calendar.getInstance()
        Log.d("Reminder", "Current Time: ${currentTime.time}")
        Log.d("Reminder", "Reminder Time: ${calendar.time}")

        if (calendar.timeInMillis <= System.currentTimeMillis()) {
            Toast.makeText(this, "Cannot set reminder for a past time", Toast.LENGTH_SHORT).show()
            return
        }

        val intent = Intent(this, ReminderReceiver::class.java).apply {
            putExtra("name", name)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val repeatInterval = when (repeatType) {
            "Once" -> 0L
            "Daily" -> AlarmManager.INTERVAL_DAY
            "Weekly" -> AlarmManager.INTERVAL_DAY * 7
            "Monthly" -> AlarmManager.INTERVAL_DAY * 30
            "Yearly" -> AlarmManager.INTERVAL_DAY * 365
            else -> 0L
        }

        if (repeatInterval > 0) {
            alarmManager.setRepeating(
                AlarmManager.RTC_WAKEUP,
                calendar.timeInMillis,
                repeatInterval,
                pendingIntent
            )
        } else {
            alarmManager.set(AlarmManager.RTC_WAKEUP, calendar.timeInMillis, pendingIntent)
        }

        Toast.makeText(this, "Reminder set!", Toast.LENGTH_SHORT).show()
    }
}
