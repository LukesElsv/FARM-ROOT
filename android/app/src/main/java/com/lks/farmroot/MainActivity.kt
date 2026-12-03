package com.lks.farmroot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lks.farmroot.ui.FarmViewModel
import com.lks.farmroot.ui.MainShell

class MainActivity : ComponentActivity() {
    private var vmRef: FarmViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val vm: FarmViewModel = viewModel()
            vmRef = vm
            MainShell(vm = vm)
        }
    }

    override fun onResume() {
        super.onResume()
        vmRef?.refreshLocalPermissionsAndChannels()
    }
}

