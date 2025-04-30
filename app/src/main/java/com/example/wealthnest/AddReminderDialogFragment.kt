package com.example.wealthnest

import android.app.DatePickerDialog
import android.app.Dialog
import android.app.TimePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.*
import androidx.fragment.app.DialogFragment
import java.util.*

class AddReminderDialogFragment(
    private val onReminderAdded: (name: String, date: String, time: String, repeatType: String) -> Unit
) : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val builder = android.app.AlertDialog.Builder(requireContext())
        val inflater = LayoutInflater.from(context)
        val dialogView = inflater.inflate(R.layout.dialog_add_reminder, null)

        val etReminderName = dialogView.findViewById<EditText>(R.id.etReminderName)
        val tvReminderDate = dialogView.findViewById<TextView>(R.id.tvReminderDate)
        val tvReminderTime = dialogView.findViewById<TextView>(R.id.tvReminderTime)
        val spinnerRepeatType = dialogView.findViewById<Spinner>(R.id.spinnerRepeatType)

        // Set up repeat type spinner
        val repeatOptions = listOf("Once", "Daily", "Weekly", "Monthly", "Yearly")
        val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, repeatOptions)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerRepeatType.adapter = adapter

        // Handle date selection
        tvReminderDate.setOnClickListener {
            val calendar = Calendar.getInstance()
            DatePickerDialog(
                requireContext(),
                { _, year, month, dayOfMonth ->
                    val formattedDate = "${dayOfMonth}/${month + 1}/$year"
                    tvReminderDate.text = formattedDate
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        // Handle time selection
        tvReminderTime.setOnClickListener {
            val calendar = Calendar.getInstance()
            TimePickerDialog(
                requireContext(),
                { _, hourOfDay, minute ->
                    val formattedTime = String.format("%02d:%02d", hourOfDay, minute)
                    tvReminderTime.text = formattedTime
                },
                calendar.get(Calendar.HOUR_OF_DAY),
                calendar.get(Calendar.MINUTE),
                true
            ).show()
        }

        // Set up dialog buttons
        builder.setView(dialogView)
            .setTitle("Add Reminder")
            .setPositiveButton("Save") { _, _ ->
                val name = etReminderName.text.toString()
                val date = tvReminderDate.text.toString()
                val time = tvReminderTime.text.toString()
                val repeatType = spinnerRepeatType.selectedItem.toString()

                if (name.isNotBlank() && date.isNotBlank() && time.isNotBlank()) {
                    onReminderAdded(name, date, time, repeatType)
                } else {
                    Toast.makeText(requireContext(), "Please fill all fields", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel") { dialog, _ ->
                dialog.dismiss()
            }

        return builder.create()
    }
}
