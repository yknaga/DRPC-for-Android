/*
 *
 *  ******************************************************************
 *  *  * Copyright (C) 2022
 *  *  * LoginScreen.kt is part of Rpc
 *  *  *  and can not be copied and/or distributed without the express
 *  *  * permission of yzziK(Vaibhav)
 *  *  *****************************************************************
 *
 *
 */

package com.my.rpc.feature_profile.ui.login

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.my.rpc.feature_profile.getUserInfo
import com.my.rpc.feature_profile.ui.component.DiscordLoginButton
import com.my.rpc.feature_profile.ui.component.DiscordLoginWebView
import com.my.rpc.preference.Prefs
import com.my.rpc.resources.R
import com.my.rpc.preference.Prefs.TOKEN
import com.my.rpc.ui.components.BackButton
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(
    onCompleted: () -> Unit,
    onBackPressed: () -> Unit
) {
    var buttonEnabledState by remember { mutableStateOf(true) }
    var uiState: LoginUiState by remember { mutableStateOf(LoginUiState.InitialState) }
    var qrMode by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val oauthLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            onCompleted()
        }
    }
    val scope = rememberCoroutineScope()
    val modalBottomSheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true
    )
    Scaffold(
        modifier = Modifier
            .fillMaxSize(),
        topBar = {
            TopAppBar(title = { },
                navigationIcon = { BackButton { onBackPressed() } })
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            when (uiState) {
                LoginUiState.InitialState -> {}
                LoginUiState.OnLoginClicked -> {
                    ModalBottomSheet(
                        onDismissRequest = {
                            uiState = LoginUiState.InitialState
                        },
                        sheetState = modalBottomSheetState,
                        dragHandle = {
                            BottomSheetDefaults.DragHandle()
                        },
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(text = "QRコードでログイン")
                                Switch(
                                    checked = qrMode,
                                    onCheckedChange = { qrMode = it }
                                )
                            }
                            if (qrMode) {
                                Text(
                                    text = "別の端末のDiscordアプリでQRコードをスキャンして承認してください。QRが小さい場合はピンチで拡大できます。",
                                    modifier = Modifier.padding(
                                        horizontal = 16.dp,
                                        vertical = 4.dp
                                    ),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            // Recreate the WebView when the mode changes so it
                            // reloads the login page with the matching UA and
                            // viewport (mobile layout vs desktop QR layout).
                            key(qrMode) {
                                DiscordLoginWebView(
                                    desktopMode = qrMode,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    Prefs[TOKEN] = it
                                    scope.launch {
                                        modalBottomSheetState.hide()
                                        uiState = LoginUiState.OnLoginCompleted
                                        getUserInfo(it, onInfoSaved = {
                                            onCompleted()
                                        })
                                    }
                                }
                            }
                        }
                    }
                }
                LoginUiState.OnLoginCompleted -> {
                    buttonEnabledState = false
                    CircularProgressIndicator()
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // OAuth login opens the authorization page in the
                // browser / Discord app, where passkey login works.
                Button(
                    onClick = {
                        oauthLauncher.launch(
                            Intent(context, OAuthLoginActivity::class.java)
                        )
                    },
                    enabled = buttonEnabledState
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_discord),
                        tint = Color.Unspecified,
                        contentDescription = "discord_login",
                        modifier = Modifier.padding(end = 5.dp)
                    )
                    Text(text = "OAuth (Recommended)")
                }
                DiscordLoginButton(
                    onClick = { uiState = LoginUiState.OnLoginClicked },
                    enabled = buttonEnabledState
                )
            }
        }
    }
}

@Preview
@Composable
fun LoginScreenPreview() {
    LoginScreen(
        onCompleted = {},
        onBackPressed = {}
    )
}