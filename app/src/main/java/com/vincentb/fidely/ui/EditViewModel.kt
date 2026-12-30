package com.vincentb.fidely.ui

import android.app.Application
import android.content.res.Resources
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.vincentb.fidely.CardsApp
import com.vincentb.fidely.data.BalanceUnit
import com.vincentb.fidely.data.DEFAULT_CURRENCY
import com.vincentb.fidely.data.LoyaltyCard
import com.vincentb.fidely.data.TemporaryDetails
import com.vincentb.fidely.data.TemporaryType
import com.vincentb.fidely.data.Ticket
import com.vincentb.fidely.data.arranged
import com.vincentb.fidely.data.currencyFor
import com.vincentb.fidely.data.hasTickets
import com.vincentb.fidely.data.parseCents
import com.vincentb.fidely.data.ticketValue
import com.vincentb.fidely.logo.LogoCandidate
import com.vincentb.fidely.logo.LogoChoice
import com.vincentb.fidely.scan.readCodeFromImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal

/** À quoi sert le code en cours de scan ou de saisie. */
enum class CodeTarget {
    /** Le code de la carte. */
    CARD,

    /** Des billets à ajouter, l'un après l'autre. */
    NEW_TICKETS,

    /** Le code du billet en cours de modification. */
    TICKET
}

/** Dernier code lu en ajoutant des billets : ajouté, ou déjà dans la carte ([number] : son rang). */
data class TicketScan(val number: Int, val added: Boolean)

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
    /** Montant ou nombre d'utilisations, tel que saisi (facultatif) ; pour un carnet, montant d'un chèque. */
    val total: String = "",
    /** Une partie du montant est déjà dépensée : la carte ne peut plus devenir un carnet de chèques. */
    val amountStarted: Boolean = false,
    /** Devise du montant (code ISO). */
    val currency: String = DEFAULT_CURRENCY,
    /** Type saisi librement quand [type] vaut « Autre » (facultatif). */
    val customType: String = "",
    val expiresOn: Long? = null,
    /** Description du billet, quand la carte n'en a qu'un (facultatif). */
    val description: String = "",
    /** Billets de la carte quand elle en réunit plusieurs, vide sinon (le code est alors [code]). */
    val tickets: List<Ticket> = emptyList(),
    val codeTarget: CodeTarget = CodeTarget.CARD,
    val lastScan: TicketScan? = null,
    /** Recherche d'un code dans une image de la galerie en cours. */
    val readingImage: Boolean = false,
    /** Billet en cours de modification, enregistré dans [tickets] à la validation seulement. */
    val ticketDraft: Ticket? = null,
    /** Carte déjà présente au même nom : on demande s'il faut y ranger les nouveaux billets. */
    val sameStore: LoyaltyCard? = null,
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

    /** Facultatif, sauf pour un carnet : sans le montant d'un chèque, il n'y aurait pas de solde. */
    val totalInvalid: Boolean
        get() = temporary && totalValue == null &&
            (total.isNotBlank() || (hasTickets && type.unit == BalanceUnit.AMOUNT))

    val hasTickets: Boolean get() = tickets.isNotEmpty()

    /** Un montant entamé ou plusieurs entrées se décomptent sur un seul code : pas d'autres billets dans ce cas. */
    val canAddTickets: Boolean
        get() = temporary && when {
            hasTickets -> true
            type.unit == BalanceUnit.AMOUNT -> !amountStarted
            else -> total.isBlank() || totalValue == 1L
        }

    /** Expiration affichée : celle de la carte, ou celle de tous ses billets s'ils ont la même. */
    val commonExpiry: Long?
        get() = if (hasTickets) tickets.map { it.expiresOn }.distinct().singleOrNull() else expiresOn

    val mixedExpiry: Boolean get() = tickets.map { it.expiresOn }.distinct().size > 1

    private companion object {
        const val MAX_COUNT_DIGITS = 4
    }
}

/** Sert à la fois à l'ajout (pas d'argument « cardId ») et à la modification d'une carte. */
class EditViewModel(app: Application, savedState: SavedStateHandle) : AndroidViewModel(app) {

    private val repository = (app as CardsApp).repository
    private val editingId: Long? = savedState.get<Long>("cardId")
    private var existing: LoyaltyCard? = null

    /** Billet à modifier directement (depuis sa description) : l'enregistrer enregistre la carte et ferme l'écran. */
    private val directTicketId: Long? = savedState.get<Long>("ticketId")?.takeIf { it > 0 }

    /** Vrai dès que l'utilisateur a choisi lui-même un logo : on n'écrase plus son choix automatiquement. */
    private var manualChoice = false
    private var searchJob: Job? = null
    private var imageJob: Job? = null

    /** L'image choisie dans la galerie ne contient aucun code lisible. */
    private val _noCodeFound = Channel<Unit>(Channel.BUFFERED)
    val noCodeFound = _noCodeFound.receiveAsFlow()

    val logoBackground: Boolean = (app as CardsApp).settings.settings.value.logoBackground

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
                val tickets = if (card.hasTickets) repository.getTickets(card.id) else emptyList()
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
                            card.type?.unit == BalanceUnit.AMOUNT ->
                                card.ticketValue
                                    ?.let { value -> BigDecimal.valueOf(value, 2).toPlainString().replace('.', ',') }
                                    .orEmpty()

                            card.total == null || card.hasTickets -> ""

                            else -> card.total.toString()
                        },
                        amountStarted = card.type?.unit == BalanceUnit.AMOUNT && !card.hasTickets &&
                            card.remaining != card.total,
                        expiresOn = card.expiresOn,
                        description = card.description.orEmpty(),
                        tickets = tickets,
                        ticketDraft = tickets.firstOrNull { ticket -> ticket.id == directTicketId },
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
        cancelImageRead()
        applyCode(code, format)
    }

    /** Lit le code d'une image de la galerie ; sans code, l'écran de scan reste ouvert et l'indique. */
    fun scanImage(uri: Uri) {
        cancelImageRead()
        _state.update { it.copy(readingImage = true) }
        imageJob = viewModelScope.launch {
            val found = readCodeFromImage(getApplication(), uri)
            _state.update { it.copy(readingImage = false) }
            if (found != null) applyCode(found.text, found.format) else _noCodeFound.send(Unit)
        }
    }

    /** L'écran de scan est quitté ou a déjà son code : le résultat de l'image ne doit plus rien changer. */
    private fun cancelImageRead() {
        imageJob?.cancel()
        _state.update { it.copy(readingImage = false) }
    }

    private fun applyCode(code: String, format: String) = _state.update { s ->
        when (s.codeTarget) {
            CodeTarget.CARD -> s.copy(code = code, format = format, previousCode = null)

            CodeTarget.NEW_TICKETS -> s.withNewTicket(code, format)

            CodeTarget.TICKET -> s.copy(
                ticketDraft = s.ticketDraft?.copy(code = code, format = format),
                codeTarget = CodeTarget.CARD
            )
        }
    }

    private fun EditUiState.withNewTicket(code: String, format: String): EditUiState {
        val current = tickets.ifEmpty { listOf(singleTicket() ?: return this) }
        val known = current.indexOfFirst { it.code == code }
        // Saisie manuelle : un numéro à la fois, puis retour au formulaire.
        val target = if (manualEntry) CodeTarget.CARD else codeTarget
        if (known >= 0) return copy(lastScan = TicketScan(known + 1, added = false), codeTarget = target)
        val all = (current + Ticket(code = code, format = format, expiresOn = commonExpiry)).arranged()
        return copy(
            tickets = all,
            total = if (type.unit == BalanceUnit.AMOUNT) total else "",
            lastScan = TicketScan(all.indexOfFirst { it.code == code } + 1, added = true),
            codeTarget = target
        )
    }

    /** Le code du formulaire, sous forme de billet. */
    private fun EditUiState.singleTicket(): Ticket? = code?.let {
        Ticket(code = it, format = format, description = description.cleaned(), expiresOn = expiresOn)
    }

    private fun String.cleaned(): String? = trim().ifEmpty { null }

    fun addTickets() = _state.update {
        it.copy(codeTarget = CodeTarget.NEW_TICKETS, manualEntry = false, lastScan = null)
    }

    fun changeTicketCode(manual: Boolean) = _state.update {
        it.copy(codeTarget = CodeTarget.TICKET, manualEntry = manual)
    }

    /** Quitte le scan ou la saisie d'un billet ; ceux déjà ajoutés restent. */
    fun closeCodeStep() {
        cancelImageRead()
        _state.update { it.copy(codeTarget = CodeTarget.CARD) }
    }

    fun editTicket(index: Int) = _state.update { it.copy(ticketDraft = it.tickets[index]) }

    fun updateTicket(change: (Ticket) -> Ticket) = _state.update { it.copy(ticketDraft = it.ticketDraft?.let(change)) }

    /** Abandonne les modifications du billet. Renvoie faux s'il faut fermer l'écran, ouvert pour ce seul billet. */
    fun cancelTicket(): Boolean {
        if (directTicketId != null) return false
        _state.update { it.copy(ticketDraft = null) }
        return true
    }

    fun saveTicket() {
        _state.update { s ->
            val draft = s.ticketDraft ?: return@update s
            val saved = draft.copy(
                label = draft.label?.cleaned(),
                groupName = draft.groupName?.cleaned(),
                description = draft.description?.cleaned()
            )
            s.copy(
                tickets = s.tickets.map { if (it.position == draft.position) saved else it }.arranged(),
                // Modification directe : le formulaire du billet reste affiché le temps d'enregistrer.
                ticketDraft = draft.takeIf { directTicketId != null }
            )
        }
        if (directTicketId != null) save()
    }

    /** Avec un seul billet restant, la carte redevient une carte ordinaire. */
    fun removeTicket(index: Int) = _state.update { s ->
        val left = s.tickets.filterIndexed { i, _ -> i != index }.arranged()
        val last = left.singleOrNull() ?: return@update s.copy(tickets = left)
        s.copy(
            tickets = emptyList(),
            code = last.code,
            format = last.format,
            description = last.description.orEmpty(),
            expiresOn = last.expiresOn
        )
    }

    fun setDescription(value: String) = _state.update { it.copy(description = value) }

    fun startManualEntry() {
        cancelImageRead()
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
        cancelImageRead()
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

    fun setExpiresOn(day: Long?) = _state.update { s ->
        s.copy(expiresOn = day, tickets = s.tickets.map { it.copy(expiresOn = day) })
    }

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

    fun dismissSameStore() = _state.update { it.copy(sameStore = null) }

    /** Range les nouveaux billets dans la carte de la même enseigne. */
    fun addToSameStore() {
        val s = _state.value
        val card = s.sameStore ?: return
        val tickets = s.tickets.ifEmpty { listOfNotNull(s.singleTicket()) }
        _state.update { it.copy(sameStore = null, saving = true) }
        viewModelScope.launch {
            repository.addTickets(card.id, tickets)
            _state.update { it.copy(saving = false, finished = true) }
        }
    }

    private fun EditUiState.cleanCustomType(): String? = customType.cleaned().takeIf { type == TemporaryType.OTHER }

    /** @param separate vrai pour créer une autre carte, même si l'enseigne en a déjà une */
    fun save(separate: Boolean = false) {
        val s = _state.value
        val code = s.code ?: return
        if (s.name.isBlank() || s.saving || s.totalInvalid) return

        _state.update { it.copy(saving = true, sameStore = null) }
        viewModelScope.launch {
            val details = if (s.temporary) {
                TemporaryDetails(
                    type = s.type,
                    total = s.totalValue,
                    expiresOn = s.expiresOn,
                    currency = s.currency.takeIf { s.type.unit == BalanceUnit.AMOUNT },
                    customType = s.cleanCustomType(),
                    description = s.description.cleaned()
                )
            } else {
                null
            }
            if (!s.isEditing && !separate && s.canAddTickets && details != null) {
                val sameStore = repository.findSameStore(s.name, details)
                if (sameStore != null) {
                    _state.update { it.copy(saving = false, sameStore = sameStore) }
                    return@launch
                }
            }
            val logoOk = repository.save(existing, s.name.trim(), code, s.format, s.logo, details, s.tickets)
            _state.update { it.copy(saving = false, finished = true, logoWarning = !logoOk) }
        }
    }

    private companion object {
        const val MAX_TYPE_LENGTH = 30
    }
}
