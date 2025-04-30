package com.example.wealthnest

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.wealthnest.databinding.ActivitySignUpBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore

class SignUpActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySignUpBinding
    private lateinit var firebaseAuth: FirebaseAuth
    private lateinit var firestore: FirebaseFirestore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        binding = ActivitySignUpBinding.inflate(layoutInflater)
        setContentView(binding.root)

        firebaseAuth = FirebaseAuth.getInstance()
        firestore = FirebaseFirestore.getInstance()

        // Fixed: Ensure sign-out before navigating to SignInActivity
        binding.textView.setOnClickListener {
            firebaseAuth.signOut() // Ensure user is logged out
            val intent = Intent(this, SignInActivity::class.java)
            startActivity(intent)
            finish() // Close SignUpActivity
        }

        binding.button.setOnClickListener {
            val email = binding.emailEt.text.toString().trim()
            val password = binding.passEt.text.toString().trim()
            val confirmPassword = binding.confirmPassEt.text.toString().trim()

            if (email.isNotEmpty() && password.isNotEmpty() && confirmPassword.isNotEmpty()) {
                if (password == confirmPassword) {
                    firebaseAuth.createUserWithEmailAndPassword(email, password)
                        .addOnCompleteListener { task ->
                            if (task.isSuccessful) {
                                val user = firebaseAuth.currentUser
                                user?.let {
                                    val username = email.substringBefore("@") // Extract username
                                    updateUsername(user, username) // Update the profile and save data
                                }
                            } else {
                                handleSignUpError(task.exception)
                            }
                        }
                } else {
                    Toast.makeText(this, "Passwords do not match!", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(this, "All fields are required!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun updateUsername(user: FirebaseUser, username: String) {
        val profileUpdates = UserProfileChangeRequest.Builder()
            .setDisplayName(username) // Set the username
            .build()

        user.updateProfile(profileUpdates).addOnCompleteListener { task ->
            if (task.isSuccessful) {
                saveUserToFirestore(user, username) // Save user details in Firestore
            } else {
                Toast.makeText(this, "Failed to update username: ${task.exception?.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun saveUserToFirestore(user: FirebaseUser, username: String) {
        val userData = hashMapOf(
            "username" to username,
            "email" to user.email
        )

        // Use username as the document ID
        firestore.collection("users").document(username)
            .set(userData)
            .addOnSuccessListener {
                firebaseAuth.signOut() // Ensure user is logged out after successful registration

                Toast.makeText(this, "Sign-up successful! Please log in.", Toast.LENGTH_SHORT).show()
                val intent = Intent(this, SignInActivity::class.java)
                startActivity(intent)
                finish() // End the current activity
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Error saving user: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun handleSignUpError(exception: Exception?) {
        if (exception is FirebaseAuthUserCollisionException) {
            Toast.makeText(this, "This email is already registered. Please log in.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Error: ${exception?.localizedMessage}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showEmailAlreadyRegisteredDialog() {
        AlertDialog.Builder(this)
            .setTitle("Email Already Registered")
            .setMessage("This email is already registered. Would you like to log in instead?")
            .setPositiveButton("Log In") { _, _ ->
                firebaseAuth.signOut() // Ensure sign out before navigating
                val intent = Intent(this, SignInActivity::class.java)
                startActivity(intent)
                finish()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
