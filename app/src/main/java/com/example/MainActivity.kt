package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.browser.BrowserViewModel
import com.example.ui.BrowserScreen

class MainActivity : ComponentActivity() {
    private lateinit var viewModel: BrowserViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as BrisaApplication
        val factory = BrowserViewModel.Factory(
            application = app,
            repository = app.container.repository,
            preferences = app.container.preferences
        )
        viewModel = ViewModelProvider(this, factory)[BrowserViewModel::class.java]

        if (savedInstanceState == null && intent?.action == Intent.ACTION_VIEW) {
            viewModel.handleIncomingUrl(intent?.dataString)
        }

        setContent {
            BrowserScreen(viewModel = viewModel)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) {
            viewModel.handleIncomingUrl(intent.dataString)
        }
    }
}
