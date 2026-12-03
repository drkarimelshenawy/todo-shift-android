package com.exmore.app.vault

import androidx.annotation.DrawableRes
import com.exmore.app.R

/** Verified brand artwork bundled with the APK; display never contacts a provider. */
@DrawableRes internal fun VaultArtwork.officialLogoRes(): Int? = when (this) {
    VaultArtwork.AMAZON -> R.drawable.vault_logo_account_amazon
    VaultArtwork.DISCORD -> R.drawable.vault_logo_account_discord
    VaultArtwork.FACEBOOK -> R.drawable.vault_logo_account_facebook
    VaultArtwork.GITHUB -> R.drawable.vault_logo_account_github
    VaultArtwork.GMAIL -> R.drawable.vault_logo_account_gmail
    VaultArtwork.ICLOUD -> R.drawable.vault_logo_account_icloud
    VaultArtwork.INSTAGRAM -> R.drawable.vault_logo_account_instagram
    VaultArtwork.LINKEDIN -> R.drawable.vault_logo_account_linkedin
    VaultArtwork.NETFLIX -> R.drawable.vault_logo_account_netflix
    VaultArtwork.OUTLOOK -> R.drawable.vault_logo_account_outlook
    VaultArtwork.PROTON -> R.drawable.vault_logo_account_proton
    VaultArtwork.REDDIT -> R.drawable.vault_logo_account_reddit
    VaultArtwork.SIGNAL -> R.drawable.vault_logo_account_signal
    VaultArtwork.SNAPCHAT -> R.drawable.vault_logo_account_snapchat
    VaultArtwork.SPOTIFY -> R.drawable.vault_logo_account_spotify
    VaultArtwork.TELEGRAM -> R.drawable.vault_logo_account_telegram
    VaultArtwork.THREADS -> R.drawable.vault_logo_account_threads
    VaultArtwork.TIKTOK -> R.drawable.vault_logo_account_tiktok
    VaultArtwork.WHATSAPP -> R.drawable.vault_logo_account_whatsapp
    VaultArtwork.X -> R.drawable.vault_logo_account_x
    VaultArtwork.YAHOO -> R.drawable.vault_logo_account_yahoo
    VaultArtwork.YOUTUBE -> R.drawable.vault_logo_account_youtube
    VaultArtwork.ETISALAT -> R.drawable.vault_logo_wallet_etisalat
    VaultArtwork.INSTAPAY -> R.drawable.vault_logo_wallet_instapay
    VaultArtwork.ORANGE -> R.drawable.vault_logo_wallet_orange
    VaultArtwork.QNB_WALLET -> R.drawable.vault_logo_wallet_qnb_wallet
    VaultArtwork.VODAFONE -> R.drawable.vault_logo_wallet_vodafone
    VaultArtwork.WE -> R.drawable.vault_logo_wallet_we
    else -> null
}

@DrawableRes internal fun VaultBankArtwork.officialLogoRes(): Int? = when (this) {
    VaultBankArtwork.AAIB -> R.drawable.vault_logo_bank_aaib
    VaultBankArtwork.ABC -> R.drawable.vault_logo_bank_abc
    VaultBankArtwork.ABK -> R.drawable.vault_logo_bank_abk
    VaultBankArtwork.ADCB -> R.drawable.vault_logo_bank_adcb
    VaultBankArtwork.ADIB -> R.drawable.vault_logo_bank_adib
    VaultBankArtwork.AGRICULTURAL -> R.drawable.vault_logo_bank_agricultural
    VaultBankArtwork.AIB -> R.drawable.vault_logo_bank_aib
    VaultBankArtwork.AL_BARAKA -> R.drawable.vault_logo_bank_al_baraka
    VaultBankArtwork.ALEX -> R.drawable.vault_logo_bank_alex
    VaultBankArtwork.ARAB -> R.drawable.vault_logo_bank_arab
    VaultBankArtwork.ATTIJARI -> R.drawable.vault_logo_bank_attijari
    VaultBankArtwork.BANKNXT -> R.drawable.vault_logo_bank_banknxt
    VaultBankArtwork.CAIRO -> R.drawable.vault_logo_bank_cairo
    VaultBankArtwork.CIB -> R.drawable.vault_logo_bank_cib
    VaultBankArtwork.CITI -> R.drawable.vault_logo_bank_citi
    VaultBankArtwork.CREDIT_AGRICOLE -> R.drawable.vault_logo_bank_credit_agricole
    VaultBankArtwork.EALB -> R.drawable.vault_logo_bank_ealb
    VaultBankArtwork.EG -> R.drawable.vault_logo_bank_eg
    VaultBankArtwork.ENBD -> R.drawable.vault_logo_bank_enbd
    VaultBankArtwork.EXPORT -> R.drawable.vault_logo_bank_export
    VaultBankArtwork.FAB -> R.drawable.vault_logo_bank_fab
    VaultBankArtwork.FAYSAL -> R.drawable.vault_logo_bank_faysal
    VaultBankArtwork.HOUSING -> R.drawable.vault_logo_bank_housing
    VaultBankArtwork.HSBC -> R.drawable.vault_logo_bank_hsbc
    VaultBankArtwork.IDB -> R.drawable.vault_logo_bank_idb
    VaultBankArtwork.MASHREQ -> R.drawable.vault_logo_bank_mashreq
    VaultBankArtwork.MED -> R.drawable.vault_logo_bank_mid
    VaultBankArtwork.MISR -> R.drawable.vault_logo_bank_misr
    VaultBankArtwork.NASSER -> R.drawable.vault_logo_bank_nasser
    VaultBankArtwork.NBE -> R.drawable.vault_logo_bank_nbe
    VaultBankArtwork.NBK -> R.drawable.vault_logo_bank_nbk
    VaultBankArtwork.QNB -> R.drawable.vault_logo_bank_qnb
    VaultBankArtwork.SAIB -> R.drawable.vault_logo_bank_saib
    VaultBankArtwork.SC -> R.drawable.vault_logo_bank_sc
    VaultBankArtwork.SUEZ -> R.drawable.vault_logo_bank_suez
    VaultBankArtwork.UNITED -> R.drawable.vault_logo_bank_united
    else -> null
}
