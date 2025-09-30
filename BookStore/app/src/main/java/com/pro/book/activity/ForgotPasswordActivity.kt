package com.pro.book.activity

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.pro.book.R
import com.pro.book.utils.StringUtil.isEmpty
import com.pro.book.utils.StringUtil.isValidEmail

class ForgotPasswordActivity : BaseActivity() {
    private var edtEmail: EditText? = null
    private var btnResetPassword: Button? = null
    private var isEnableButtonResetPassword = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_forgot_password)

        initToolbar()
        initUi()
        initListener()
    }

    private fun initToolbar() {
        val imgToolbarBack = findViewById<ImageView>(R.id.img_toolbar_back)
        val tvToolbarTitle = findViewById<TextView>(R.id.tv_toolbar_title)
        imgToolbarBack.setOnClickListener { finish() }
        tvToolbarTitle.text = getString(R.string.reset_password)
    }

    private fun initUi() {
        edtEmail = findViewById(R.id.edt_email)
        btnResetPassword = findViewById(R.id.btn_reset_password)
    }

    private fun initListener() {
        edtEmail!!.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {}

            override fun afterTextChanged(s: Editable) {
                if (!isEmpty(s.toString())) {
                    edtEmail!!.setBackgroundResource(R.drawable.bg_white_corner_16_border_main)
                } else {
                    edtEmail!!.setBackgroundResource(R.drawable.bg_white_corner_16_border_gray)
                }

                if (!isEmpty(s.toString())) {
                    isEnableButtonResetPassword = true
                    btnResetPassword!!.setBackgroundResource(R.drawable.bg_button_enable_corner_16)
                } else {
                    isEnableButtonResetPassword = false
                    btnResetPassword!!.setBackgroundResource(R.drawable.bg_button_disable_corner_16)
                }
            }
        })

        btnResetPassword!!.setOnClickListener { onClickValidateResetPassword() }
    }

    private fun onClickValidateResetPassword() {
        if (!isEnableButtonResetPassword) return
        val strEmail = edtEmail!!.text.toString().trim { it <= ' ' }
        if (isEmpty(strEmail)) {
            Toast.makeText(
                this@ForgotPasswordActivity,
                getString(R.string.msg_email_require), Toast.LENGTH_SHORT
            ).show()
        } else if (!isValidEmail(strEmail)) {
            Toast.makeText(
                this@ForgotPasswordActivity,
                getString(R.string.msg_email_invalid), Toast.LENGTH_SHORT
            ).show()
        } else {
            // Test Firebase connection first
            testFirebaseConnection()
            resetPassword(strEmail)
        }
    }

    private fun testFirebaseConnection() {
        Log.d("ForgotPassword", "=== TESTING FIREBASE CONNECTION ===")
        val auth = FirebaseAuth.getInstance()
        Log.d("ForgotPassword", "Firebase Auth: $auth")
        Log.d("ForgotPassword", "Firebase App: ${auth.app}")
        Log.d("ForgotPassword", "Firebase App Name: ${auth.app.name}")
        Log.d("ForgotPassword", "Firebase App Options: ${auth.app.options}")
    }

    private fun resetPassword(email: String) {
        showProgressDialog(true)
        val auth = FirebaseAuth.getInstance()
        
        Log.d("ForgotPassword", "=== DEBUG FORGOT PASSWORD ===")
        Log.d("ForgotPassword", "Email: $email")
        Log.d("ForgotPassword", "Firebase Auth Instance: $auth")
        Log.d("ForgotPassword", "Current User: ${auth.currentUser?.email}")

        auth.sendPasswordResetEmail(email)
            .addOnCompleteListener { task: Task<Void?> ->
                showProgressDialog(false)
                Log.d("ForgotPassword", "Task completed. Success: ${task.isSuccessful}")
                
                if (task.isSuccessful) {
                    Log.d("ForgotPassword", "✅ Reset email sent successfully to: $email")
                    Toast.makeText(
                        this@ForgotPasswordActivity,
                        "✅ Email đã được gửi đến: $email\nVui lòng kiểm tra hộp thư (kể cả Spam)",
                        Toast.LENGTH_LONG
                    ).show()
                    edtEmail!!.setText("")
                } else {
                    Log.e("ForgotPassword", "❌ Failed to send reset email", task.exception)
                    Log.e("ForgotPassword", "Exception type: ${task.exception?.javaClass?.simpleName}")
                    Log.e("ForgotPassword", "Exception message: ${task.exception?.message}")
                    
                    val errorMessage = when (val exception = task.exception) {
                        is FirebaseAuthException -> {
                            Log.e("ForgotPassword", "Firebase Auth Exception - Error Code: ${exception.errorCode}")
                            when (exception.errorCode) {
                                "ERROR_USER_NOT_FOUND" -> {
                                    Log.e("ForgotPassword", "User not found for email: $email")
                                    "❌ Email '$email' không tồn tại trong hệ thống"
                                }
                                "ERROR_INVALID_EMAIL" -> {
                                    Log.e("ForgotPassword", "Invalid email format: $email")
                                    "❌ Email không đúng định dạng"
                                }
                                "ERROR_TOO_MANY_REQUESTS" -> {
                                    Log.e("ForgotPassword", "Too many requests")
                                    "❌ Quá nhiều lần thử. Vui lòng thử lại sau 15 phút"
                                }
                                else -> {
                                    Log.e("ForgotPassword", "Other Firebase error: ${exception.errorCode} - ${exception.message}")
                                    "❌ Lỗi Firebase: ${exception.errorCode} - ${exception.message}"
                                }
                            }
                        }
                        else -> {
                            Log.e("ForgotPassword", "Other exception: ${exception?.javaClass?.simpleName} - ${exception?.message}")
                            "❌ Lỗi không xác định: ${exception?.message}"
                        }
                    }
                    Toast.makeText(
                        this@ForgotPasswordActivity,
                        errorMessage,
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .addOnFailureListener { exception ->
                showProgressDialog(false)
                Log.e("ForgotPassword", "❌ OnFailureListener triggered", exception)
                Toast.makeText(
                    this@ForgotPasswordActivity,
                    "❌ Lỗi gửi email: ${exception.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
    }
}