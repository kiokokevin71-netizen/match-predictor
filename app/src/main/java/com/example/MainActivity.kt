package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ui.MatchPredictorRoot
import com.example.ui.MatchPredictorViewModel
import com.example.ui.theme.MatchPredictorTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MatchPredictorViewModel by viewModels {
        MatchPredictorViewModel.Factory((application as MatchPredictorApp).container.repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MatchPredictorTheme {
                MatchPredictorRoot(viewModel = viewModel)
            }
        }
    }
}
