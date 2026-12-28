package com.vincentb.fidely.data

import java.util.Currency
import java.util.Locale

/** Devises proposées (code ISO 4217), toutes à deux décimales : les montants sont enregistrés en centimes. */
val CURRENCIES = listOf(
    "EUR", "CHF", "GBP", "USD", "CAD", "AUD", "NZD", "DKK", "NOK", "SEK", "PLN", "CZK", "RON", "MAD", "BRL", "MXN"
)

const val DEFAULT_CURRENCY = "EUR"

/** Devise du pays de [locale] si elle est proposée, sinon l'euro. */
fun currencyFor(locale: Locale): String = runCatching { Currency.getInstance(locale)?.currencyCode }.getOrNull()
    ?.takeIf { it in CURRENCIES }
    ?: DEFAULT_CURRENCY
