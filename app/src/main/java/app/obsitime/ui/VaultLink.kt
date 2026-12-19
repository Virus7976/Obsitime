package app.obsitime.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.obsi.core.data.NoteKeeper
import app.obsi.core.share.ObsiSetup
import app.obsi.core.share.SharedSetup
import app.obsi.core.ui.Onboarding
import app.obsi.core.ui.rememberVaultPicker
import app.obsitime.ObsiTimeApp

/** Links the vault in one tap from anywhere: at the vault another Obsi app uses when there is one. */
class VaultLink(
    /** The vault another Obsi app on this phone uses, or null. */
    val other: ObsiSetup?,
    /** Opens Android's folder picker: at [other]'s folder when [useOther], else wherever it opens. */
    val launch: (useOther: Boolean) -> Unit,
)

/**
 * Core's vault picker with the same settings change core's first-run vault step makes (that step is private to
 * core's walk-through).
 */
@Composable
fun rememberVaultLink(): VaultLink {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as ObsiTimeApp
    var others by remember { mutableStateOf(emptyList<ObsiSetup>()) }
    var from by remember { mutableStateOf<ObsiSetup?>(null) }
    LaunchedEffect(Unit) { others = runCatching { SharedSetup.fromOthers(ctx) }.getOrDefault(emptyList()) }
    val picker = rememberVaultPicker { uri ->
        val setup = from
        from = null
        if (setup != null) app.settings.update { NoteKeeper.firstLink(it, SharedSetup.apply(it, setup, uri.toString())) }
        else {
            val name = Uri.decode(uri.toString()).substringAfterLast(':').substringAfterLast('/').ifBlank { "Vault" }
            app.settings.update {
                val old = Onboarding.linkedVault(it).takeIf { o -> o.isNotBlank() && o != name }
                NoteKeeper.firstLink(it, it.copy(
                    vaults = (it.vaults - listOfNotNull(old).toSet() + name).distinct(),
                    vault = name,
                    vaultFolders = it.vaultFolders - listOfNotNull(old).toSet() + (name to uri.toString()),
                    vaultFolderUri = uri.toString(),
                ))
            }
        }
        val name = app.settings.value.vault
        if (name.isNotBlank()) app.vaults.refresh(name, force = true)
        NoteKeeper.vaultPicked()
        // ObsiTimeApp sees the new folder and reads the vault; the time kept on the phone moves in then.
    }
    val other = others.firstOrNull { it.folder.isNotBlank() }
    return VaultLink(other) { useOther ->
        val o = other.takeIf { useOther }
        from = o
        picker.launch(o?.let { Uri.parse(it.folder) })
    }
}
