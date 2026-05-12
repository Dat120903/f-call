package com.fcall.app.ui.dialer

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.telecom.TelecomManager
import androidx.appcompat.app.AppCompatActivity
import com.fcall.app.databinding.ActivityDialerBinding
import dagger.hilt.android.AndroidEntryPoint

/**
 * Dialer activity - required for default dialer app
 * Handles tel: intents and dial actions
 */
@AndroidEntryPoint
class DialerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDialerBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDialerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupUI()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        intent?.let { handleIntent(it) }
    }

    private fun handleIntent(intent: Intent) {
        val action = intent.action
        val data = intent.data

        when (action) {
            Intent.ACTION_DIAL, Intent.ACTION_VIEW -> {
                data?.let { uri ->
                    if (uri.scheme == "tel") {
                        val number = uri.schemeSpecificPart
                        binding.etPhoneNumber.setText(number)
                    }
                }
            }
            else -> { /* Ignore other actions */ }
        }
    }

    private fun setupUI() {
        binding.apply {
            btnCall.setOnClickListener {
                val number = etPhoneNumber.text.toString()
                if (number.isNotEmpty()) {
                    makeCall(number)
                }
            }
            
            // Number pad buttons
            btn0.setOnClickListener { appendDigit("0") }
            btn1.setOnClickListener { appendDigit("1") }
            btn2.setOnClickListener { appendDigit("2") }
            btn3.setOnClickListener { appendDigit("3") }
            btn4.setOnClickListener { appendDigit("4") }
            btn5.setOnClickListener { appendDigit("5") }
            btn6.setOnClickListener { appendDigit("6") }
            btn7.setOnClickListener { appendDigit("7") }
            btn8.setOnClickListener { appendDigit("8") }
            btn9.setOnClickListener { appendDigit("9") }
            btnStar.setOnClickListener { appendDigit("*") }
            btnHash.setOnClickListener { appendDigit("#") }
            
            btnBackspace.setOnClickListener {
                val text = etPhoneNumber.text.toString()
                if (text.isNotEmpty()) {
                    etPhoneNumber.setText(text.dropLast(1))
                }
            }
        }
    }

    private fun appendDigit(digit: String) {
        val current = binding.etPhoneNumber.text.toString()
        binding.etPhoneNumber.setText(current + digit)
    }

    private fun makeCall(number: String) {
        val telecomManager = getSystemService(TELECOM_SERVICE) as TelecomManager
        val uri = Uri.fromParts("tel", number, null)
        
        val extras = Bundle()
        telecomManager.placeCall(uri, extras)
    }
}
