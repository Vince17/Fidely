package com.vincentb.fidely.ui

import android.app.Application
import android.content.res.Resources
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.vincentb.fidely.CardsApp
import com.vincentb.fidely.data.BalanceUnit
import com.vincentb.fidely.data.DEFAULT_CURRENCY
import com.vincentb.fidely.data.LoyaltyCard
import com.vincentb.fidely.data.TemporaryDetails
import com.vincentb.fidely.data.TemporaryType
import com.vincentb.fidely.data.currencyFor
import com.vincentb.fidely.data.parseCents
import com.vincentb.fidely.logo.LogoCandidate
import com.vincentb.fidely.logo.LogoChoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal

data class EditUiState(
    val isEditing: Boolean = false,
    /** Vrai pendant le chargement de la carte à modifier. */
    val loading: Boolean = false,
    /** null tant qu'aucun code n'a été scanné ou saisi (étape « scan » ou « saisie manuelle »). */
    val code: String? = null,
    /** Étape de saisie du code : saisie manuelle du numéro plutôt que l'appareil photo. */
    val manualEntry: Boolean = false,
    /** Code remplacé pendant un changement de code : sert à préremplir la saisie et à annuler. */
    val previousCode: String? = null,
    val previousFormat: String = "QR_CODE",
    val format: String = "QR_CODE",
    val name: String = "",
    /** Carte temporaire plutôt que carte de fidélité ; les champs qui suivent ne servent que dans ce cas. */
    val temporary: Boolean = false,
    val type: TemporaryType = TemporaryType.GIFT,
    /** Montant ou nombre d'utilisations, tel que saisi (facultatif). */
    val total: String = "",
    /** Devise du montant (code ISO). */
    val currency: String = DEFAULT_CURRENCY,
    /** Type saisi librement quand [type] vaut « Autre » (facultatif). */
    val customType: String = "",
    val expiresOn: Long? = null,
    val candidates: List<LogoCandidate> = emptyList(),
    val searching: Boolean = false,
    val logo: LogoChoice = LogoChoice.None,
    val existingLogoFile: String? = null,
    val saving: Boolean = false,
    val finished: Boolean = false,
    val logoWarning: Boolean = false
) {
    /** Total en centimes ou en nombre, null si le champ est vide ou mal rempli. */
    val totalValue: Long?
        get() = if (type.unit == BalanceUnit.AMOUNT) {
            parseCents(total)
        } else {
            total.trim().takeIf { it.length <= MAX_COUNT_DIGITS }?.toLongOrNull()?.takeIf { it > 0 }
        }

    val totalInvalid: Boolean get() = temporary && total.isNotBlank() && totalValue == null

    private companion object {
        const val MAX_COUNT_DIGITS = 4
    }
}

/** Sert à la fois à l'ajout (pas d'argument « cardId ») et à la modification d'une carte. */
class EditViewModel(app: Application, savedState: SavedStateHandle) : AndroidViewModel(app) {

    private val repository = (app as CardsApp).repository
    private val editingId: Long? = savedState.get<Long>("cardId")
    private var existing: LoyaltyCard? = null

    /** Vrai dès que l'utilisateur a choisi lui-même un logo : on n'écrase plus son choix automatiquement. */
    private var manualChoice = false
    private var searchJob: Job? = null

    private val _state = MutableStateFlow(
        EditUiState(
            isEditing = editingId != null,
            loading = editingId != null,
            temporary = savedState.get<Boolean>("temporary") == true,
            // Pays du téléphone, et non langue de l'application (qui n'a pas toujours de pays).
            currency = currencyFor(Resources.getSystem().configuration.locales[0])
        )
    )
    val state: StateFlow<EditUiState> = _state.asStateFlow()

    init {
        if (editingId != null) {
            viewModelScope.launch {
                val card = repository.getById(editingId) ?: return@launch
                existing = card
                manualChoice = true
                _state.update {
                    it.copy(
                        loading = false,
                        code = card.code,
                        format = card.format,
                        name = card.name,
                        temporary = card.type != null,
                        type = card.type ?: it.type,
                        total = when {
                            card.total == null -> ""

                            card.type?.unit == BalanceUnit.AMOUNT ->
                                BigDecimal.valueOf(card.total, 2).toPlainString().replace('.', ',')

                            else -> card.total.toString()
                        },
                        expiresOn = card.expiresOn,
                        currency = if (card.type?.unit == BalanceUnit.AMOUNT) {
                            card.currency ?: DEFAULT_CURRENCY
                        } else {
                            it.currency
                        },
                        customType = card.customType.orEmpty(),
                        existingLogoFile = card.logoFile,
                        logo = if (card.logoFile != null) LogoChoice.Keep else LogoChoice.None
                    )
                }
            }
        }
    }

    /** Code obtenu par le scanner ou par la saisie manuelle. */
    fun onScanned(code: String, format: String) {
        _state.update { it.copy(code = code, format = format, previousCode = null) }
    }

    fun startManualEntry() {
        _state.update { it.copy(manualEntry = true) }
    }

    fun startScan() {
        _state.update { it.copy(manualEntry = false) }
    }

    /** Depuis le formulaire : remplace le code actuel, par scan ou par saisie manuelle. */
    fun changeCode(manual: Boolean) {
        _state.update {
            it.copy(
                previousCode = it.code,
                previousFormat = it.format,
                code = null,
                manualEntry = manual
            )
        }
    }

    /** Annule un changement de code en cours. Renvoie faux s'il n'y en avait pas. */
    fun cancelCodeChange(): Boolean {
        val previous = _state.value.previousCode ?: return false
        _state.update { it.copy(code = previous, format = it.previousFormat, previousCode = null) }
        return true
    }

    fun setTemporary(value: Boolean) = _state.update { it.copy(temporary = value) }

    fun setType(type: TemporaryType) = _state.update {
        // Un montant n'a pas de sens comme nombre d'entrées, et inversement.
        it.copy(type = type, total = if (type.unit == it.type.unit) it.total else "")
    }

    fun setTotal(value: String) = _state.update { it.copy(total = value) }

    fun setCurrency(code: String) = _state.update { it.copy(currency = code) }

    fun setCustomType(value: String) = _state.update { it.copy(customType = value.take(MAX_TYPE_LENGTH)) }

    fun setExpiresOn(day: Long?) = _state.update { it.copy(expiresOn = day) }

    fun onNameChange(value: String) {
        _state.update { it.copy(name = value) }
        searchJob?.cancel()

        val query = value.trim()
        if (query.length < 2) {
            _state.update {
                it.copy(
                    candidates = emptyList(),
                    searching = false,
                    logo = if (manualChoice) it.logo else LogoChoice.None
                )
            }
            return
        }

        searchJob = viewModelScope.launch {
            delay(500) // laisse finir la frappe avant d'interroger le réseau
            _state.update { it.copy(searching = true) }
            val results = try {
                repository.logoSearch.search(query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            _state.update { s ->
                s.copy(
                    candidates = results,
                    searching = false,
                    logo = when {
                        manualChoice -> s.logo
                        results.isNotEmpty() -> LogoChoice.Remote(results.first().imageUrl)
                        else -> LogoChoice.None
                    }
                )
            }
        }
    }

    fun selectLogo(choice: LogoChoice) {
        manualChoice = true
        _state.update { it.copy(logo = choice) }
    }

    fun save() {
        val s = _state.value
        val code = s.code ?: return
        if (s.name.isBlank() || s.saving || s.totalInvalid) return

        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val details = if (s.temporary) {
                TemporaryDetails(
                    type = s.type,
                    total = s.totalValue,
                    expiresOn = s.expiresOn,
                    currency = s.currency.takeIf { s.type.unit == BalanceUnit.AMOUNT },
                    customType = s.customType.trim().takeIf { s.type == TemporaryType.OTHER && it.isNotEmpty() }
                )
            } else {
                null
            }
            val logoOk = repository.save(existing, s.name.trim(), code, s.format, s.logo, details)
            _state.update { it.copy(saving = false, finished = true, logoWarning = !logoOk) }
        }
    }

    private companion object {
        const val MAX_TYPE_LENGTH = 30
    }
}
