package com.mozian.imposter.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import com.mozian.imposter.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts

@Composable
fun AuthScreen(app: AppState, previewEmail: String = "", previewNewAccount: Boolean = false,
               previewBiometric: Boolean = false, previewPassword: String = "") {
    var showTerms by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var newAccount by remember { mutableStateOf(previewNewAccount) }
    var email by remember { mutableStateOf(previewEmail.ifBlank { app.api.lastEmail ?: "" }) }
    var password by remember { mutableStateOf(previewPassword) }
    var code by remember { mutableStateOf("") }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // The button lights only when the two fields could actually be sent: a real-looking address and
    // six characters. Nothing is sent to find that out.
    val canSubmit = password.length >= 6 && validEmail(email)

    Box(modifier = Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding().navigationBarsPadding()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Wordmark(210) }
            RowSpacer(10)
            // His own line, character for character as he wrote it. English, so it is laid out left
            // to right on purpose: inside the Arabic app the question mark otherwise jumps to the
            // front of the sentence.
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalLayoutDirection provides
                    androidx.compose.ui.unit.LayoutDirection.Ltr
            ) {
                Text("Who Is The Imposter? \uD83D\uDD75\uD83C\uDFFB\u200D\u2642", style = MaterialTheme.typography.bodyLarge,
                    color = Palette.TextDim, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            if (app.accountDeleted) {
                RowSpacer(14)
                Box(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(Palette.Mint.copy(alpha = 0.14f)).padding(12.dp)
                ) {
                    Text(
                        Say.g("اتمسح حسابك خلاص. لو سجلت تاني بنفس الإيميل، هتبقى حساب جديد من الأول.", "اتمسح حسابك خلاص. لو سجلتي تاني بنفس الإيميل، هتبقى حساب جديد من الأول."),
                        style = MaterialTheme.typography.bodyMedium, color = Palette.Mint
                    )
                }
            }
            RowSpacer(28)

            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(Palette.Surface).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TabButton("دخول", !newAccount, Modifier.weight(1f)) { newAccount = false; app.clearError() }
                TabButton("حساب جديد", newAccount, Modifier.weight(1f)) { newAccount = true; app.clearError() }
            }
            RowSpacer(18)

            Field(email, { email = it }, "الإيميل", autofill = "username")
            RowSpacer(12)
            Field(password, { password = it }, "الباسورد", password = true, eye = true,
                autofill = if (newAccount) "newpassword" else "password")
            if (app.needsCode) {
                RowSpacer(12)
                Field(code, { code = it }, "الكود اللي وصلك على الإيميل", paste = true)
                RowSpacer(10)
                PrimaryButton(if (app.busy) "بنأكد…" else "أكّد الحساب", enabled = code.trim().length >= 4 && !app.busy, color = Palette.Gold) {
                    app.clearError()
                    app.confirmSignup(email, code) { code = "" }
                }
            }
            RowSpacer(18)
            ErrorBanner(app.error) { app.clearError() }
            RowSpacer(8)
            PrimaryButton(
                when {
                    app.busy -> "لحظة…"
                    newAccount -> Say.g("اعمل حساب", "اعملي حساب")
                    else -> "دخول"
                },
                enabled = canSubmit && !app.busy,
                color = Palette.Gold
            ) {
                app.clearError()
                if (newAccount) app.signUpEmail(email, password) else app.signInEmail(email, password)
            }
            RowSpacer(14)
            // Only on a phone that has a fingerprint or face enrolled, and only when a session was
            // saved behind the Keystore key. Otherwise the button does not exist at all.
            val bioActivity = ctx as? androidx.fragment.app.FragmentActivity
            // Two conditions, both about this phone: the player turned the fingerprint on inside
            // the settings, and a session is actually stored to unlock. Anything less and the
            // button is not on this screen at all.
            if (previewBiometric || (bioActivity != null && app.biometricReady(ctx))) {
                GhostButton("الدخول بالبصمة") { if (bioActivity != null) app.biometricSignIn(bioActivity) }
                RowSpacer(10)
            }
            GoogleButton { app.clearError(); app.startGoogleAuth(ctx) }
            if (!newAccount) {
                // Only where it makes sense: someone signing in, not someone making an account.
                RowSpacer(6)
                Box(Modifier.fillMaxWidth().clickable { app.screen = Screen.Reset }.padding(10.dp),
                    contentAlignment = Alignment.Center) {
                    Text("نسيت كلمة السر؟", style = MaterialTheme.typography.titleMedium, color = Palette.Gold)
                }
            }
            RowSpacer(10)
            // Reachable before any account exists, so nobody has to play first to read the rules.
            Box(Modifier.fillMaxWidth().clickable { showTerms = true }.padding(10.dp),
                contentAlignment = Alignment.Center) {
                Text("الشروط وسياسة الخصوصية", style = MaterialTheme.typography.labelLarge, color = Palette.TextDim)
            }
            RowSpacer(8)
            CreditLine()
        }
    }
    if (showTerms) TermsDialog { showTerms = false }
}

@Composable
fun TabButton(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.height(48.dp).clip(RoundedCornerShape(11.dp))
            .background(if (selected) Palette.Gold else Palette.Surface)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (selected) Palette.BgDeep else Palette.TextDim,
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            maxLines = 1, softWrap = false)
    }
}

/**
 * The last thing between a tap and a deleted account: what goes, and that nothing brings it back.
 */
@Composable
fun DeleteAccountSheet(app: AppState, close: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(26.dp))
            .background(Palette.Surface).padding(20.dp)
    ) {
        Text("مسح الحساب للأبد؟", style = MaterialTheme.typography.headlineMedium, color = Palette.Text)
        RowSpacer(12)
        Text(
            "كل حاجة في الحساب ده هتتمسح خلاص ومش هترجع تاني: اسمك، صورتك، الكوينز، الأصدقاء، وكل روم عملتها.",
            style = MaterialTheme.typography.bodyLarge, color = Palette.Text
        )
        RowSpacer(10)
        Text(
            Say.g("لو سجلت تاني بنفس الإيميل بعد كده، هتبقى حساب جديد من الأول، مش الحساب ده.", "لو سجلتي تاني بنفس الإيميل بعد كده، هتبقى حساب جديد من الأول، مش الحساب ده."),
            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim
        )
        RowSpacer(16)
        ErrorBanner(app.error) { app.clearError() }
        PrimaryButton(
            if (app.busy) "بنمسح…" else Say.g("نعم، امسح الحساب", "نعم، امسحي الحساب"),
            enabled = !app.busy, color = Palette.CrimsonDeep, contentColor = Palette.Text
        ) { app.deleteAccount() }
        RowSpacer(8)
        GhostButton("لا، رجّعني") { close() }
    }
}
