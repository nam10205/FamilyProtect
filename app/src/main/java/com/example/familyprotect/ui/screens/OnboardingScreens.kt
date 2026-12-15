package com.example.familyprotect.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familyprotect.R
import com.example.familyprotect.core.AccountStore
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.FontScaleTier
import com.example.familyprotect.core.UsageFocus
import com.example.familyprotect.ui.*
import com.example.familyprotect.ui.theme.Fp
import com.example.familyprotect.ui.theme.FpType
import kotlinx.coroutines.delay

private enum class OnboardingStep {
    SPLASH,
    WELCOME,
    INTENT,
    PROFILE,
    TRUSTED_CONTACT,
    SUPPORTER_LINK,
}

@Composable
fun ConsentScreen(state: AppState) {
    val initialStep = remember(state.args) {
        when (state.args["step"]) {
            "intent" -> OnboardingStep.INTENT
            "profile" -> OnboardingStep.PROFILE
            "trusted" -> OnboardingStep.TRUSTED_CONTACT
            "supporter" -> OnboardingStep.SUPPORTER_LINK
            else -> if (state.args["skipSplash"] == "1") OnboardingStep.WELCOME else OnboardingStep.SPLASH
        }
    }
    var step by remember(initialStep) { mutableStateOf(initialStep) }

    val contacts by FamilyStore.contacts.collectAsState()
    val savedOwner by FamilyStore.ownerNameFlow.collectAsState()
    val profile by AccountStore.profileFlow.collectAsState()

    var ownerInput by remember(savedOwner) { mutableStateOf(savedOwner) }
    var contactDialogOpen by remember { mutableStateOf(false) }

    if (step == OnboardingStep.SPLASH) {
        LaunchedEffect(Unit) {
            delay(850)
            if (step == OnboardingStep.SPLASH) step = OnboardingStep.WELCOME
        }
    }

    BackHandler(enabled = step != OnboardingStep.SPLASH && step != OnboardingStep.WELCOME) {
        step = when (step) {
            OnboardingStep.SUPPORTER_LINK -> OnboardingStep.TRUSTED_CONTACT
            OnboardingStep.TRUSTED_CONTACT -> OnboardingStep.PROFILE
            OnboardingStep.PROFILE -> OnboardingStep.INTENT
            OnboardingStep.INTENT -> OnboardingStep.WELCOME
            else -> step
        }
    }

    AnimatedContent(
        targetState = step,
        transitionSpec = {
            if (initialState == OnboardingStep.SPLASH) {
                fadeIn(tween(260)) togetherWith fadeOut(tween(200))
            } else {
                val forward = targetState.ordinal > initialState.ordinal
                val dir = if (forward) 1 else -1
                (slideInHorizontally(tween(260, easing = WarmEase)) { dir * it / 5 } + fadeIn(tween(200))) togetherWith
                    (slideOutHorizontally(tween(220, easing = WarmEase)) { -dir * it / 6 } + fadeOut(tween(150)))
            }
        },
        label = "onboarding",
    ) { currentStep ->
        when (currentStep) {
            OnboardingStep.SPLASH -> SplashOnboardingStep(
                onFinishNow = { step = OnboardingStep.WELCOME },
            )
            OnboardingStep.WELCOME -> WelcomeOnboardingStep(
                hasPendingShare = state.hasPendingShare,
                onStart = { step = OnboardingStep.INTENT },
                onSignInExisting = {
                    AccountStore.markOnboardingCompleted()
                    state.agree()
                    state.go(Screen.Home)
                    state.args = mapOf("sub" to "auth")
                    state.go(Screen.Settings)
                },
                onSkipToHome = {
                    AccountStore.markOnboardingCompleted()
                    state.agree()
                    state.go(Screen.Home)
                },
            )
            OnboardingStep.INTENT -> IntentOnboardingStep(
                selected = profile.usageFocus,
                onSelect = { AccountStore.setUsageFocus(it) },
                onBack = { step = OnboardingStep.WELCOME },
                onContinue = { step = OnboardingStep.PROFILE },
            )
            OnboardingStep.PROFILE -> ProfileOnboardingStep(
                name = ownerInput,
                onNameChange = { ownerInput = it },
                fontScale = profile.fontScale,
                onSelectFontScale = { AccountStore.setFontScale(it) },
                onBack = { step = OnboardingStep.INTENT },
                onSkip = {
                    step = OnboardingStep.TRUSTED_CONTACT
                },
                onContinue = {
                    FamilyStore.ownerName = ownerInput.trim()
                    step = OnboardingStep.TRUSTED_CONTACT
                },
            )
            OnboardingStep.TRUSTED_CONTACT -> TrustedContactOnboardingStep(
                contactsCount = contacts.size,
                primaryName = contacts.firstOrNull()?.name,
                primaryRelation = contacts.firstOrNull()?.relation.orEmpty(),
                primaryPhone = contacts.firstOrNull()?.phone.orEmpty(),
                onBack = { step = OnboardingStep.PROFILE },
                onAddContact = { contactDialogOpen = true },
                onSkip = { step = OnboardingStep.SUPPORTER_LINK },
                onContinue = { step = OnboardingStep.SUPPORTER_LINK },
            )
            OnboardingStep.SUPPORTER_LINK -> SupporterLinkOnboardingStep(
                onBack = { step = OnboardingStep.TRUSTED_CONTACT },
                onContinuePermissions = {
                    FamilyStore.ownerName = ownerInput.trim()
                    AccountStore.markOnboardingCompleted()
                    state.agree()
                },
                onPairTelegramNow = {
                    FamilyStore.ownerName = ownerInput.trim()
                    AccountStore.markOnboardingCompleted()
                    state.agree()
                    state.go(Screen.Pair)
                },
            )
        }
    }

    if (contactDialogOpen) {
        ContactEditorDialog(
            initial = null,
            existing = contacts,
            editingIndex = null,
            onSave = { saved ->
                FamilyStore.setContacts(upsertContact(contacts, saved, null))
                contactDialogOpen = false
            },
            onDismiss = { contactDialogOpen = false },
        )
    }
}

/* ======================= STEP 1: SPLASH ======================= */

@Composable
private fun SplashOnboardingStep(onFinishNow: () -> Unit) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Fp.Bg)
            .clickable(
                interactionSource = null,
                indication = null,
                onClickLabel = tr("Tiếp tục", "Continue"),
                onClick = onFinishNow,
            )
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val viewportHeight = maxHeight
        Column(
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = viewportHeight)
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(152.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.matchParentSize().border(1.dp, Fp.BrandTint, CircleShape))
                Box(Modifier.size(124.dp).background(Fp.SageSoft, CircleShape))
                Image(
                    painter = painterResource(R.drawable.fp_logo_mark),
                    contentDescription = null,
                    modifier = Modifier.size(100.dp),
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "FamilyProtect",
                style = FpType.Hero.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
                color = Fp.BrandDark,
                textAlign = TextAlign.Center,
            )
            Text(
                tr("Để người thân luôn có thể giúp nhau đúng lúc", "So family can always step in at the right time"),
                style = FpType.Body,
                color = Fp.Ink2,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 300.dp).padding(top = 8.dp),
            )
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(32.dp))
            Column(
                Modifier.widthIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Divider()
                PartnerStrip(inset = 0.dp)
            }
        }
    }
}

/* ======================= STEP 2: WELCOME ======================= */

@Composable
private fun WelcomeOnboardingStep(
    hasPendingShare: Boolean,
    onStart: () -> Unit,
    onSignInExisting: () -> Unit,
    onSkipToHome: () -> Unit,
) {
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Fp.Bg).safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val viewportHeight = maxHeight
        Column(
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = viewportHeight)
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    Image(
                        painter = painterResource(R.drawable.fp_logo_header),
                        contentDescription = "FamilyProtect",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.widthIn(max = 144.dp).fillMaxWidth().aspectRatio(960f / 265f),
                    )
                }
                TextButton(
                    onClick = onSkipToHome,
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = Fp.Brand),
                ) {
                    Text(
                        tr("Dùng ngay", "Use now"),
                        style = FpType.Label.copy(fontWeight = FontWeight.SemiBold),
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(16.dp))
            if (hasPendingShare) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Fp.WarnTint)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(FpIcons.ScanText, null, tint = Fp.Warn, modifier = Modifier.size(20.dp))
                    Text(
                        tr(
                            "Bạn vừa chia sẻ nội dung cần kiểm tra. Hoàn tất bước đầu hoặc bấm \"Dùng ngay\" để kiểm tra liền.",
                            "Shared content is queued for checking. Finish setup or tap \"Use now\" to inspect it immediately.",
                        ),
                        style = FpType.Small.copy(fontWeight = FontWeight.Medium),
                        color = Fp.Warn,
                    )
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Fp.SageSoft),
            ) {
                EmbraceMotif(Modifier.align(Alignment.TopEnd).offset(x = 18.dp, y = (-24).dp).size(144.dp))
                Column(
                    Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        tr("Để người thân luôn có thể giúp nhau đúng lúc.", "So family can always help at the right moment."),
                        style = FpType.Hero,
                        color = Fp.BrandDark,
                    )
                    Text(
                        tr(
                            "Cảnh báo sớm trước cuộc gọi, đường dẫn hay giao dịch đáng ngờ và kết nối người thân ngay khi cần — không theo dõi điện thoại cá nhân.",
                            "Early alerts on risky calls, links, or transfers and quick family help when needed — without monitoring private activity.",
                        ),
                        style = FpType.Body,
                        color = Fp.Ink2,
                    )
                }
            }

            Spacer(Modifier.weight(2f))
            Spacer(Modifier.height(24.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FpButton(
                    text = tr("Bắt đầu thiết lập", "Start setup"),
                    onClick = onStart,
                    big = true,
                )
                FpButton(
                    text = tr("Đăng nhập", "Sign in"),
                    onClick = onSignInExisting,
                    tone = Tone.Outline,
                )
            }
        }
    }
}

@Composable
private fun WelcomeFeature(title: String, description: String, icon: ImageVector) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(44.dp).background(Fp.SageSoft, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Fp.Brand, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = FpType.Section, color = Fp.Ink)
            Text(description, style = FpType.Label, color = Fp.Ink2)
        }
    }
}

/* ======================= PROGRESS HEADER ======================= */

@Composable
private fun OnboardingTopBar(
    stepIndex: Int,
    totalSteps: Int = 4,
    onBack: () -> Unit,
    skipLabel: String? = null,
    onSkip: (() -> Unit)? = null,
) {
    val progress by animateFloatAsState(
        targetValue = (stepIndex.toFloat() / totalSteps.toFloat()).coerceIn(0.15f, 1f),
        animationSpec = tween(260, easing = WarmEase),
        label = "onboardProgress",
    )
    Column(Modifier.fillMaxWidth().background(Fp.Bg).statusBarsPadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .warmPress(onClick = onBack)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(FpIcons.Back, contentDescription = tr("Quay lại", "Back"), tint = Fp.Brand, modifier = Modifier.size(22.dp))
            }
            Text(
                tr("Bước $stepIndex / $totalSteps", "Step $stepIndex of $totalSteps"),
                style = FpType.Small.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                color = Fp.Ink2,
            )
            if (skipLabel != null && onSkip != null) {
                Box(
                    Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .warmPress(onClick = onSkip)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(skipLabel, style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = Fp.Brand)
                }
            } else {
                Spacer(Modifier.width(48.dp))
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(Fp.BgDeep),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(Fp.Brand),
            )
        }
    }
}

/* ======================= STEP 3: USAGE INTENT ======================= */

@Composable
private fun IntentOnboardingStep(
    selected: UsageFocus,
    onSelect: (UsageFocus) -> Unit,
    onBack: () -> Unit,
    onContinue: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        OnboardingTopBar(stepIndex = 1, onBack = onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(22.dp))
            Text(
                tr("Bạn dùng FamilyProtect theo nhu cầu nào?", "How do you plan to use FamilyProtect?"),
                style = FpType.Display,
                color = Fp.Ink,
            )
            Text(
                tr("Không khóa cứng vai trò — bạn luôn có thể thay đổi trong mục Tài khoản.", "Never locked to one role — switch anytime in Account."),
                style = FpType.Body,
                color = Fp.Ink2,
                modifier = Modifier.padding(top = 8.dp),
            )

            Spacer(Modifier.height(22.dp))
            val choices = listOf(
                Triple(
                    UsageFocus.SELF,
                    tr("Bảo vệ bản thân hằng ngày", "Protect myself"),
                    tr("Tự kiểm tra tin nhắn lạ, chặn link xấu và gọi xác minh nhanh.", "Self-check suspicious messages, risky links, and call saved contacts."),
                ),
                Triple(
                    UsageFocus.FAMILY_SUPPORT,
                    tr("Hỗ trợ bảo vệ bố mẹ, người thân", "Help protect my family"),
                    tr("Thiết lập sẵn cho người thân dùng và nhận tóm tắt khi họ cần giúp.", "Set up protection for a relative and review help requests."),
                ),
                Triple(
                    UsageFocus.BOTH,
                    tr("Cả hai nhu cầu trên", "Both"),
                    tr("Vừa chủ động phòng tránh cho bản thân, vừa đồng hành cùng gia đình.", "Personal scam checks plus family verification support."),
                ),
            )
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                choices.forEach { (focus, title, sub) ->
                    val on = selected == focus
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (on) Fp.SageSoft else Fp.Paper)
                            .border(if (on) 1.5.dp else 1.dp, if (on) Fp.Brand else Fp.Line, RoundedCornerShape(18.dp))
                            .warmPress(onClick = { onSelect(focus) }, role = Role.RadioButton)
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, style = FpType.Title.copy(fontWeight = FontWeight.SemiBold), color = Fp.Ink)
                            Text(sub, style = FpType.Small, color = Fp.Ink2, modifier = Modifier.padding(top = 3.dp))
                        }
                        Box(
                            Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(if (on) Fp.Brand else Color.Transparent)
                                .border(2.dp, if (on) Fp.Brand else Fp.LineStrong, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (on) Icon(FpIcons.Check, null, tint = Fp.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        Foot {
            FpButton(text = tr("Tiếp tục", "Continue"), onClick = onContinue, big = true)
        }
    }
}

/* ======================= STEP 4: MINIMAL PROFILE ======================= */

@Composable
private fun ProfileOnboardingStep(
    name: String,
    onNameChange: (String) -> Unit,
    fontScale: FontScaleTier,
    onSelectFontScale: (FontScaleTier) -> Unit,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onContinue: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Fp.Bg).imePadding()) {
        OnboardingTopBar(stepIndex = 2, onBack = onBack, skipLabel = tr("Bỏ qua", "Skip"), onSkip = onSkip)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(22.dp))
            Text(
                tr("Hồ sơ tối giản trên thiết bị", "Simple profile on this device"),
                style = FpType.Display,
                color = Fp.Ink,
            )
            Text(
                tr("Không cần tạo tài khoản hay mật khẩu để bắt đầu sử dụng.", "No account or complex password needed to get started."),
                style = FpType.Body,
                color = Fp.Ink2,
                modifier = Modifier.padding(top = 6.dp),
            )

            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                FamilyPortrait(name = name, relation = "", size = 64.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        name.trim().ifBlank { tr("Hồ sơ cục bộ", "Local profile") },
                        style = FpType.Headline,
                        color = Fp.Ink,
                    )
                    Text(
                        tr("Tên hiển thị khi cần gọi hoặc gửi nhờ hỗ trợ", "Shown on your home header & support cards"),
                        style = FpType.Small,
                        color = Fp.Ink2,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            OutlinedTextField(
                value = name,
                onValueChange = onNameChange,
                singleLine = true,
                textStyle = FpType.Body,
                shape = RoundedCornerShape(14.dp),
                placeholder = { Text(tr("Ví dụ: Mẹ Hoa, Bác An (không bắt buộc)", "e.g. Mom, Dad (optional)"), style = FpType.Body, color = Fp.Ink3) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Fp.Paper,
                    unfocusedContainerColor = Fp.Paper,
                    focusedBorderColor = Fp.Brand,
                    unfocusedBorderColor = Fp.LineStrong,
                    focusedTextColor = Fp.Ink,
                    unfocusedTextColor = Fp.Ink,
                    cursorColor = Fp.Brand,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(24.dp))
            Text(tr("CỠ CHỮ HIỂN THỊ", "TEXT SIZE"), style = FpType.Eyebrow, color = Fp.Ink2)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val sizes = listOf(
                    FontScaleTier.NORMAL to tr("Cỡ vừa", "Standard"),
                    FontScaleTier.LARGE to tr("Cỡ lớn", "Large"),
                    FontScaleTier.EXTRA_LARGE to tr("Rất lớn", "Extra large"),
                )
                sizes.forEach { (tier, label) ->
                    val on = fontScale == tier
                    Box(
                        Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (on) Fp.Brand else Fp.Paper)
                            .border(1.dp, if (on) Fp.Brand else Fp.LineStrong, RoundedCornerShape(14.dp))
                            .warmPress(onClick = { onSelectFontScale(tier) })
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, style = FpType.Label.copy(fontWeight = FontWeight.SemiBold), color = if (on) Fp.White else Fp.Ink)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        Foot {
            FpButton(text = tr("Tiếp tục", "Continue"), onClick = onContinue, big = true)
        }
    }
}

/* ======================= STEP 5: TRUSTED CONTACT ======================= */

@Composable
private fun TrustedContactOnboardingStep(
    contactsCount: Int,
    primaryName: String?,
    primaryRelation: String,
    primaryPhone: String,
    onBack: () -> Unit,
    onAddContact: () -> Unit,
    onSkip: () -> Unit,
    onContinue: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        OnboardingTopBar(stepIndex = 3, onBack = onBack, skipLabel = tr("Làm sau", "Later"), onSkip = onSkip)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(22.dp))
            Text(
                tr("Thêm một người thân tin cậy", "Add a trusted relative"),
                style = FpType.Display,
                color = Fp.Ink,
            )
            Text(
                tr("Lưu số điện thoại của con hoặc người thân để gọi lại kiểm chứng nhanh khi có người lạ hỏi tiền.", "Save a trusted number to call back quickly whenever someone pushes for money."),
                style = FpType.Body,
                color = Fp.Ink2,
                modifier = Modifier.padding(top = 8.dp),
            )

            Spacer(Modifier.height(22.dp))
            if (primaryName != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Fp.Paper)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FamilyPortrait(name = primaryName, relation = primaryRelation, size = 50.dp)
                    Column(Modifier.weight(1f)) {
                        Text(primaryName, style = FpType.Title.copy(fontWeight = FontWeight.SemiBold), color = Fp.Ink)
                        val sub = listOfNotNull(primaryRelation.takeIf { it.isNotBlank() }, formatPhoneDigits(primaryPhone)).joinToString(" · ")
                        Text(sub, style = FpType.Label.copy(fontFeatureSettings = "tnum"), color = Fp.Ink2)
                    }
                    StatusPill(tr("Đã lưu", "Saved"), tone = TileTone.Ok)
                }
                Spacer(Modifier.height(14.dp))
                EditorialRow(
                    title = tr("Thêm thêm người thân khác ($contactsCount đã lưu)", "Add another relative ($contactsCount saved)"),
                    icon = FpIcons.Plus,
                    divider = false,
                    onClick = onAddContact,
                )
            } else {
                Divider()
                EditorialRow(
                    title = tr("Người được gọi KHÔNG cần cài FamilyProtect", "Recipient doesn't need the app"),
                    sub = tr("Cuộc gọi xác minh mở trình quay số thông thường của điện thoại.", "Uses standard Android phone dialing directly."),
                    icon = FpIcons.Phone,
                )
                EditorialRow(
                    title = tr("Lưu số riêng, không dùng như xác thực tài khoản", "Saved locally for verification"),
                    sub = tr("Chỉ phục vụ gọi kiểm chứng và tách biệt hoàn toàn với tài khoản đăng nhập.", "Used for verification calls — separate from login identity."),
                    icon = FpIcons.UserCheck,
                    divider = false,
                )
            }
            Spacer(Modifier.height(16.dp))
        }
        Foot {
            if (primaryName != null) {
                FpButton(text = tr("Tiếp tục", "Continue"), onClick = onContinue, big = true)
            } else {
                FpButton(text = tr("Thêm số tin cậy", "Add trusted number"), onClick = onAddContact, icon = FpIcons.Plus, big = true)
                FpButton(text = tr("Bỏ qua bước này", "Skip for now"), onClick = onSkip, tone = Tone.Outline)
            }
        }
    }
}

/* ======================= STEP 6: SUPPORTER LINK & TWO-WAY CONSENT ======================= */

@Composable
private fun SupporterLinkOnboardingStep(
    onBack: () -> Unit,
    onContinuePermissions: () -> Unit,
    onPairTelegramNow: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Fp.Bg)) {
        OnboardingTopBar(stepIndex = 4, onBack = onBack, skipLabel = tr("Để sau", "Later"), onSkip = onContinuePermissions)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(22.dp))
            Text(
                tr("Liên kết người hỗ trợ & Đồng thuận 2 chiều", "Supporter link & two-way consent"),
                style = FpType.Display,
                color = Fp.Ink,
            )
            Text(
                tr("FamilyProtect hiện kết nối người hỗ trợ qua bot Telegram chính thức để không bắt người thân phải cài thêm ứng dụng phức tạp.", "Supporters currently connect via our Telegram channel so relatives don't have to install a separate app."),
                style = FpType.Body,
                color = Fp.Ink2,
                modifier = Modifier.padding(top = 8.dp),
            )

            Spacer(Modifier.height(18.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Fp.Paper)
                    .padding(horizontal = 16.dp),
            ) {
                EditorialRow(
                    title = tr("Kết nối với ai & khi nào gửi", "Who connects & when alerts send"),
                    sub = tr("Chỉ gửi khi cả hai bên xác nhận mã ghép cặp và bạn bấm gửi hoặc bật chia sẻ cảnh báo.", "Sent only after mutual pairing confirmation and your consent."),
                    icon = FpIcons.Users,
                )
                EditorialRow(
                    title = tr("Dữ liệu chia sẻ tối giản", "Minimal summary only"),
                    sub = tr("Gửi tên tình huống, thời điểm và tối đa 3 dấu hiệu. Không gửi SMS gốc, OTP hay GPS.", "Shares title, time, and up to 3 signs — never raw SMS, OTP, or GPS."),
                    icon = FpIcons.EyeOff,
                )
                EditorialRow(
                    title = tr("Người hỗ trợ làm gì & cách ngừng", "What supporters do & disconnecting"),
                    sub = tr("Họ xem tóm tắt và gọi lại xác minh cho bạn. Bạn có thể hủy liên kết chỉ với 1 chạm.", "They review summaries and call you back; disconnect anytime in 1 tap."),
                    icon = FpIcons.Unlink,
                    divider = false,
                )
            }
            Spacer(Modifier.height(16.dp))
        }
        Foot {
            FpButton(
                text = tr("Tiếp tục thiết lập quyền cơ bản", "Continue to permissions"),
                onClick = onContinuePermissions,
                big = true,
            )
            FpButton(
                text = tr("Tạo mã mời Telegram ngay", "Create Telegram invite now"),
                onClick = onPairTelegramNow,
                tone = Tone.Outline,
                icon = FpIcons.Send,
            )
        }
    }
}
