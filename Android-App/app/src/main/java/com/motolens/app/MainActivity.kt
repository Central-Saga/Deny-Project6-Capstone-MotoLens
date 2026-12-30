package com.motolens.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.motolens.app.ui.navigation.MotoLensAppRoot
import com.motolens.app.ui.theme.MotoLensTheme
import com.motolens.app.ui.viewmodel.MotoLensViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: MotoLensViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MotoLensTheme {
                MotoLensAppRoot(viewModel = viewModel)
            }
        }
    }
}
