package com.tgk.studio.feature.settings.accounts

import com.tgk.studio.core.i18n.TgkI18n
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tgk.studio.core.result.TgkResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AccountsUiState(
    val accounts: List<ConnectedAccountUi> = emptyList(),
    val loading: Boolean = true,
    val busy: Boolean = false,
    val notice: String? = null,
    val noticeIsError: Boolean = false,
    val issues: Map<LoginPlatform, String?> = emptyMap(),
)

@HiltViewModel
class AccountsViewModel @Inject constructor(
    private val gateway: AccountLoginGateway,
) : ViewModel() {

    private val _state = MutableStateFlow(
        AccountsUiState(issues = LoginPlatform.entries.associateWith { gateway.loginIssue(it) }),
    )
    val state: StateFlow<AccountsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val list = runCatching { gateway.accounts() }.getOrDefault(emptyList())
            _state.update { it.copy(accounts = list, loading = false) }
        }
    }

    fun loginIntent(platform: LoginPlatform): Intent? =
        when (val result = gateway.createLoginIntent(platform)) {
            is TgkResult.Success -> result.data
            is TgkResult.Failure -> {
                showNotice(result.error.userMessage, isError = true)
                null
            }
        }

    fun onLoginResult(platform: LoginPlatform, data: Intent?) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, notice = null) }
            val outcome = gateway.handleLoginResult(platform, data)
            val list = runCatching { gateway.accounts() }.getOrDefault(_state.value.accounts)
            _state.update { current ->
                when (outcome) {
                    is TgkResult.Success -> current.copy(
                        accounts = list, busy = false, notice = outcome.data, noticeIsError = false,
                    )
                    is TgkResult.Failure -> current.copy(
                        accounts = list, busy = false, notice = outcome.error.userMessage, noticeIsError = true,
                    )
                }
            }
        }
    }

    fun disconnect(account: ConnectedAccountUi) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, notice = null) }
            val outcome = gateway.disconnect(account)
            val list = runCatching { gateway.accounts() }.getOrDefault(emptyList())
            _state.update { current ->
                when (outcome) {
                    is TgkResult.Success -> current.copy(
                        accounts = list, busy = false, notice = TgkI18n.t("${account.name} disconnected.", "${account.name} disconnect ho gaya."), noticeIsError = false,
                    )
                    is TgkResult.Failure -> current.copy(
                        accounts = list, busy = false, notice = outcome.error.userMessage, noticeIsError = true,
                    )
                }
            }
        }
    }

    fun savedClientIds(): Pair<String, String> = gateway.savedClientIds()

    fun saveClientIds(youTubeClientId: String, facebookAppId: String) {
        gateway.saveClientIds(youTubeClientId, facebookAppId)
        _state.update { it.copy(issues = LoginPlatform.entries.associateWith { p -> gateway.loginIssue(p) }) }
        showNotice(TgkI18n.t("Saved. Now just tap Login.", "Save ho gaya. Ab seedha Login dabao."), isError = false)
    }

    fun reportIssue(message: String) = showNotice(message, isError = true)

    fun dismissNotice() = _state.update { it.copy(notice = null) }

    private fun showNotice(message: String, isError: Boolean) =
        _state.update { it.copy(notice = message, noticeIsError = isError) }
}
