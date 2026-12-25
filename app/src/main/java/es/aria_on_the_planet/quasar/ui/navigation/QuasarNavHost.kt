package es.aria_on_the_planet.quasar.ui.navigation

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import es.aria_on_the_planet.quasar.R
import es.aria_on_the_planet.quasar.data.media.ImagePrepareOptions
import es.aria_on_the_planet.quasar.ui.account.AccountUiContext
import es.aria_on_the_planet.quasar.ui.component.layout.ForegroundScope
import es.aria_on_the_planet.quasar.ui.component.account.LocalAccountActions
import es.aria_on_the_planet.quasar.data.account.AccountContext
import es.aria_on_the_planet.quasar.di.AppContainer
import es.aria_on_the_planet.quasar.domain.model.NotificationType
import es.aria_on_the_planet.quasar.domain.model.Post
import es.aria_on_the_planet.quasar.domain.model.PostActionType
import es.aria_on_the_planet.quasar.domain.model.User
import es.aria_on_the_planet.quasar.domain.model.settings.AccountSettings
import es.aria_on_the_planet.quasar.domain.model.settings.DeviceSettings
import es.aria_on_the_planet.quasar.domain.model.settings.ColumnLayout
import androidx.compose.ui.unit.Dp
import es.aria_on_the_planet.quasar.ui.component.layout.LocalFloatingPanelInset
import es.aria_on_the_planet.quasar.ui.timeline.visibleColumnCount
import es.aria_on_the_planet.quasar.ui.pullnotification.NotificationOpenRequest
import es.aria_on_the_planet.quasar.ui.pullnotification.PullNotificationTarget
import es.aria_on_the_planet.quasar.ui.component.media.MediaClick
import es.aria_on_the_planet.quasar.ui.component.post.LocalOwnPostActions
import es.aria_on_the_planet.quasar.ui.composer.ComposerScreen
import es.aria_on_the_planet.quasar.ui.composer.ComposerSession
import es.aria_on_the_planet.quasar.ui.composer.DraftStore
import es.aria_on_the_planet.quasar.ui.composer.LocalOpenMediaPickerSettings
import es.aria_on_the_planet.quasar.ui.composer.PostEditorHost
import es.aria_on_the_planet.quasar.ui.follows.FollowListScreen
import es.aria_on_the_planet.quasar.ui.follows.FollowListTab
import es.aria_on_the_planet.quasar.ui.follows.FollowListViewModel
import es.aria_on_the_planet.quasar.ui.hashtag.HashtagScreen
import es.aria_on_the_planet.quasar.ui.hashtag.HashtagViewModel
import es.aria_on_the_planet.quasar.ui.personal.FollowRequestsScreen
import es.aria_on_the_planet.quasar.ui.personal.FollowRequestsViewModel
import es.aria_on_the_planet.quasar.ui.personal.PersonalPostList
import es.aria_on_the_planet.quasar.ui.personal.PersonalPostsScreen
import es.aria_on_the_planet.quasar.ui.personal.PersonalPostsViewModel
import es.aria_on_the_planet.quasar.ui.search.SearchScreen
import es.aria_on_the_planet.quasar.ui.search.SearchViewModel
import es.aria_on_the_planet.quasar.ui.login.LoginScreen
import es.aria_on_the_planet.quasar.ui.login.ReloginTarget
import es.aria_on_the_planet.quasar.ui.mediaviewer.mediaViewerEntry
import es.aria_on_the_planet.quasar.ui.mediaviewer.MediaViewerArgs
import es.aria_on_the_planet.quasar.ui.openlink.OpenLinkScreen
import es.aria_on_the_planet.quasar.ui.openlink.OpenLinkViewModel
import es.aria_on_the_planet.quasar.ui.openlink.hashtagOfUrl
import es.aria_on_the_planet.quasar.ui.post.PostHistoryScreen
import es.aria_on_the_planet.quasar.ui.post.PostHistoryViewModel
import es.aria_on_the_planet.quasar.ui.post.PostScreen
import es.aria_on_the_planet.quasar.ui.post.PostViewModel
import es.aria_on_the_planet.quasar.ui.profile.ProfileScreen
import es.aria_on_the_planet.quasar.ui.profile.ProfileViewModel
import es.aria_on_the_planet.quasar.ui.reactions.AccountReactionsScreen
import es.aria_on_the_planet.quasar.ui.reactions.AccountReactionsViewModel
import es.aria_on_the_planet.quasar.ui.reactions.PostReactionsScreen
import es.aria_on_the_planet.quasar.ui.reactions.PostReactionsTab
import es.aria_on_the_planet.quasar.ui.reactions.PostReactionsViewModel
import es.aria_on_the_planet.quasar.ui.settings.AnimationSettingsPage
import es.aria_on_the_planet.quasar.ui.settings.ConfirmationSettingsPage
import es.aria_on_the_planet.quasar.ui.settings.DisplaySettingsPage
import es.aria_on_the_planet.quasar.ui.settings.NotificationSettingsPage
import es.aria_on_the_planet.quasar.ui.settings.ExperimentalSettingsPage
import es.aria_on_the_planet.quasar.ui.settings.UnknownMediaSettingsPage
import es.aria_on_the_planet.quasar.ui.settings.LicenseDetailPage
import es.aria_on_the_planet.quasar.ui.settings.LicensesPage
import es.aria_on_the_planet.quasar.ui.settings.PostingSettingsPage
import es.aria_on_the_planet.quasar.ui.settings.SettingsTopPage
import es.aria_on_the_planet.quasar.ui.settings.TranslationSettingsPage
import es.aria_on_the_planet.quasar.ui.component.post.LocalPostTranslations
import es.aria_on_the_planet.quasar.ui.settings.TimelineSettingsPage
import es.aria_on_the_planet.quasar.ui.settings.UpdateAccountSettings
import es.aria_on_the_planet.quasar.ui.settings.PostMenuSettingsPage
import es.aria_on_the_planet.quasar.ui.timeline.toDrawerAccounts
import es.aria_on_the_planet.quasar.ui.timeline.ColumnType
import es.aria_on_the_planet.quasar.ui.timeline.TimelineScreen
import es.aria_on_the_planet.quasar.ui.timeline.TimelineViewModel
import es.aria_on_the_planet.quasar.data.account.AccountKey
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * アプリの全画面。画面の行き来は Navigation 3 のバックスタック ([Route]) で、Activity は MainActivity 1 つ。
 * 画面 (`ProfileScreen` 等) へのコールバックは [Navigator] から組み立て、画面の中では [LocalNavigator] でも引ける。
 *
 * * アカウントごとに作り直される (MainActivity の `AccountScope`)。ログイン中は `[Timeline]`、ログアウト中は `[Login]` から始まる。
 *   アカウントの追加はログイン中に `Login` を積み、ログインできたら使うアカウントが変わって作り直される。
 * * ViewModel・`rememberSaveable` は画面 (エントリ) ごと。下に積まれた画面はコンポジションから外れる
 *   (ストリーミング・インライン再生は今までの「別の Activity を開くと止まる」と同じく止まる)。
 * * ログイン中のアカウントの依存 ([AccountUiContext]) を各画面に渡す。ViewModel にはそのデータ層の分 ([AccountContext]) を渡し、
 *   ViewModel は寿命の間ずっと同じものを使う。
 * * 書きかけの投稿 (`DraftStore`) はアカウントごとにここで開く (どの画面から復元されても使えるように)。
 *
 * @param account 使っているアカウントの依存 (ログアウト中は `null`)。作り直されるまで変わらない。
 * @param externalLinks 他のアプリから「Quasar で開く」に共有された URL・`@user@domain` (`linkQueryOf`)。
 *   今の画面の上に開く (ログアウト中なら Toast)。
 * @param homeRequests ホームの画面のショートカットで開くアカウント (MainActivity が切り替え済み)。[account] のものなら
 *   タイムラインだけに戻してホームのカラムを出す。別のアカウントのもの (切り替えで作り直される前の画面に届いた) は無視する
 *   (作り直した画面はタイムラインのホームから始まる)。
 * @param notificationOpens Android の通知 (通知の確認) をタップして開くもの (MainActivity が切り替え済み)。[account] のものなら
 *   タイムラインの上にポスト・プロフィールを開く (通知のカラムならタイムラインに戻してそのカラム)。受け取ったら `null` にする。
 *   別のアカウントのもの (切り替えで作り直される前の画面に届いた) は残しておき、作り直した画面が受け取る。
 * @param onExit 一番下の画面で「戻る」(Activity を閉じる)。
 */
@Composable
fun QuasarNavHost(
    container: AppContainer,
    account: AccountUiContext?,
    externalLinks: Flow<String> = emptyFlow(),
    homeRequests: Flow<AccountKey> = emptyFlow(),
    notificationOpens: MutableStateFlow<NotificationOpenRequest?> = remember { MutableStateFlow(null) },
    onExit: () -> Unit,
) {
    val backStack = rememberNavBackStack(if (account == null) Route.Login else Route.Timeline)

    // ログアウト中はログインの画面だけ (復元した状態が別の形でも直す)
    LaunchedEffect(account) {
        if (account == null && backStack.toList() != listOf(Route.Login)) backStack.resetTo(Route.Login)
    }
    LaunchedEffect(account) {
        if (account != null) {
            account.draftStore.open()
            account.panelDraftStore.open()
        }
    }

    val context = LocalContext.current
    LaunchedEffect(externalLinks) {
        externalLinks.collect { query ->
            if (account == null) {
                Toast.makeText(context, R.string.open_link_not_logged_in, Toast.LENGTH_SHORT).show()
            } else {
                // タグのページは検索では引けないので URL から直接開く。同じものを続けて共有されたら積まない
                val route = hashtagOfUrl(query)?.let(Route::Hashtag) ?: Route.OpenLink(query)
                if (backStack.lastOrNull() != route) backStack.add(route)
            }
        }
    }
    // タイムラインにカラム (ショートカットならホーム) を出させる。タイムラインを作り直す前に届いても受け取れるよう溜めておく
    val showColumn = remember { Channel<ColumnType>(Channel.CONFLATED) }
    val showColumnFlow = remember(showColumn) { showColumn.receiveAsFlow() }
    LaunchedEffect(homeRequests) {
        homeRequests.collect { key ->
            if (account == null || account.account.key != key) return@collect
            if (backStack.toList() != listOf(Route.Timeline)) backStack.resetTo(Route.Timeline)
            showColumn.trySend(ColumnType.Home)
        }
    }
    LaunchedEffect(notificationOpens, account) {
        notificationOpens.collect { request ->
            if (request == null || account == null || account.account.key != request.key) return@collect
            if (!notificationOpens.compareAndSet(request, null)) return@collect
            if (backStack.toList() != listOf(Route.Timeline)) backStack.resetTo(Route.Timeline)
            when (val target = request.target) {
                is PullNotificationTarget.Post -> backStack.add(Route.Post(target.statusId))
                is PullNotificationTarget.Profile -> backStack.add(Route.Profile(target.accountId))
                PullNotificationTarget.Notifications -> showColumn.trySend(ColumnType.Notifications)
            }
        }
    }
    // 幅の広い画面では、ポスト・プロフィール等をタイムラインの上に浮かぶパネルで開く (docs/tablet-layout.md)
    val panel = remember(backStack) { DetailPanelState(pop = { backStack.removeLastOrNull() }) }
    val navigator = remember(backStack) { BackStackNavigator(backStack, panel, onExit) }
    val panelInset: () -> Dp = remember(panel) { { panel.coveredWidth } }
    val openMediaPickerSettings: () -> Unit = remember(backStack) { { backStack.add(Route.SettingsExperimental) } }
    val backDamping = remember { PredictiveBackDamping() }
    val settings by container.deviceSettings.settings.collectAsStateWithLifecycle()
    SideEffect {
        settings?.let {
            backDamping.settings = it.predictiveBack
            panel.backSettings = it.predictiveBack
        }
    }
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val panelEnabled = visibleColumnCount(settings?.display?.columnLayout ?: ColumnLayout.Auto, windowWidth) >= 2
    // メディアビューアは下の画面に重ねる。詳細のパネルも下の画面 (タイムライン) に重ねる
    val sceneStrategies = remember(panel, panelEnabled) {
        listOf(OverlaySceneStrategy<NavKey>(), DetailPanelSceneStrategy(panel, panelEnabled))
    }
    CompositionLocalProvider(
        LocalNavigator provides navigator,
        // ポストのメニューのブロック等・ブラウザで開く。ログアウト中は無い
        LocalAccountActions provides account?.accountActions,
        // 自分のポストの編集・削除。編集の投稿欄はどの画面から開いても全画面の上に重ねる (PostEditorHost)
        LocalOwnPostActions provides account?.postEditStore,
        LocalPostTranslations provides container.postTranslations,
        // パネルの幅は出入りの間毎フレーム変わるので、値ではなく読む関数を渡す (読むのはレイアウトの段階)
        LocalFloatingPanelInset provides panelInset,
        // 埋め込みのメディアのピッカーが開けなかったときのスナックバーから、そのスイッチのある「実験的機能」へ
        LocalOpenMediaPickerSettings provides openMediaPickerSettings,
    ) {
        Box(Modifier.fillMaxSize()) {
            // 編集の投稿欄 (PostEditorHost) は全画面の上に重なる
            val editor = account?.let { it.postEditStore.editor.collectAsStateWithLifecycle().value }
            ForegroundScope(editor == null) {
                NavDisplay(
                    backStack = backStack,
                    onBack = {
                        backDamping.onBack()
                        navigator.back()
                    },
                    entryDecorators = listOf(
                        rememberSaveableStateHolderNavEntryDecorator(),
                        rememberViewModelStoreNavEntryDecorator(),
                        rememberPredictiveBackDampingDecorator(backDamping),
                    ),
                    sceneStrategies = sceneStrategies,
                    transitionSpec = { pushTransition() },
                    popTransitionSpec = { popTransition() },
                    predictivePopTransitionSpec = { predictivePopTransition(backDamping.settings.transitionMillis) },
                    entryProvider = entryProvider<NavKey> {
                        entry<Route.Login> {
                            // ログイン中なら追加のログイン (戻るボタンで今のアカウントに戻る)
                            LoginScreen(container.oauthLogin, onBack = if (account != null) navigator::back else null)
                        }
                        entry<Route.Relogin> {
                            WithSession(account) { ui ->
                                val stored by container.accountStore.state.collectAsStateWithLifecycle()
                                val target = stored.find(ui.account.key)
                                LoginScreen(
                                    container.oauthLogin,
                                    onBack = navigator::back,
                                    relogin = target?.let { ReloginTarget(it.key, it.serverUrl, it.label) },
                                )
                            }
                        }
                        entry<Route.Timeline> {
                            WithSession(account) {
                                TimelineEntry(container, it, showColumnFlow, onAddAccount = { backStack.add(Route.Login) })
                            }
                        }
                        entry<Route.Profile>(metadata = DetailPanelSceneStrategy.panel()) { key -> WithSession(account) { ProfileEntry(container, it, key, navigator) } }
                        entry<Route.FollowList>(metadata = DetailPanelSceneStrategy.panel()) { key -> WithSession(account) { FollowListEntry(it, key, navigator) } }
                        entry<Route.Hashtag>(metadata = DetailPanelSceneStrategy.panel()) { key -> WithSession(account) { HashtagEntry(it, key, navigator) } }
                        entry<Route.PersonalPosts>(metadata = DetailPanelSceneStrategy.panel()) { key ->
                            WithSession(account) { PersonalPostsEntry(it, key, navigator) }
                        }
                        entry<Route.Search>(metadata = DetailPanelSceneStrategy.panel()) {
                            WithSession(account) { SearchEntry(it, navigator) }
                        }
                        entry<Route.FollowRequests>(metadata = DetailPanelSceneStrategy.panel()) {
                            WithSession(account) { FollowRequestsEntry(it, navigator) }
                        }
                        entry<Route.AccountReactions>(metadata = DetailPanelSceneStrategy.panel()) { key ->
                            WithSession(account) { AccountReactionsEntry(it, key, navigator) }
                        }
                        entry<Route.PostReactions>(metadata = DetailPanelSceneStrategy.panel()) { key ->
                            WithSession(account) { PostReactionsEntry(it, key, navigator) }
                        }
                        entry<Route.Post>(metadata = DetailPanelSceneStrategy.panel()) { key -> WithSession(account) { PostEntry(it, key, navigator) } }
                        entry<Route.PostHistory>(metadata = DetailPanelSceneStrategy.panel()) { key ->
                            WithSession(account) { PostHistoryEntry(it, key, navigator) }
                        }
                        entry<Route.OpenLink>(metadata = DetailPanelSceneStrategy.panel()) { key ->
                            WithSession(account) { ui ->
                                OpenLinkEntry(ui, key, navigator) { backStack.replace(key, it) }
                            }
                        }
                        entry<Route.Composer> { key -> WithSession(account) { ComposerEntry(it, key, navigator) } }
                        mediaViewerEntry(container, onBack = navigator::back)
                        settingsEntries(container, account, navigator) { backStack.add(it) }
                    }.trackingForeground(backStack),
                )
            }
            account?.let { PostEditorHost(it.postEditStore) }
        }
    }
}

/** ログイン中だけ中身を出す (ログアウト中に復元されたエントリは、バックスタックを作り直すまで何も出さない)。 */
@Composable
private fun WithSession(account: AccountUiContext?, content: @Composable (AccountUiContext) -> Unit) {
    if (account != null) content(account)
}

private fun NavBackStack<NavKey>.resetTo(root: Route) {
    clear()
    add(root)
}

/**
 * [from] を [to] に置き換える ([from] が既に無ければ何もしない)。すぐ下が [to] なら [from] を外すだけ
 * (同じキーを隣り合わせに積まない。開いていたポストを共有から開き直したとき)。
 */
private fun NavBackStack<NavKey>.replace(from: Route, to: Route) {
    val index = lastIndexOf(from)
    when {
        index < 0 -> Unit
        getOrNull(index - 1) == to -> removeAt(index)
        else -> set(index, to)
    }
}

/** [Navigator] の本体: バックスタックに積む。 */
private class BackStackNavigator(
    private val backStack: NavBackStack<NavKey>,
    private val panel: DetailPanelState,
    private val onExit: () -> Unit,
) : Navigator {
    override fun openProfile(user: User) {
        backStack.add(Route.Profile(user.inServerId))
    }

    override fun openPost(statusId: String) {
        backStack.add(Route.Post(statusId))
    }

    override fun openHashtag(name: String) {
        backStack.add(Route.Hashtag(name))
    }

    override fun openFollowList(accountId: String, tab: FollowListTab) {
        backStack.add(Route.FollowList(accountId, tab))
    }

    override fun openAccountReactions(account: User, type: NotificationType, posts: List<Post>) {
        backStack.add(Route.AccountReactions(account.inServerId, type, posts.map { it.statusId }.distinct()))
    }

    override fun openPostReactions(post: Post, tab: PostReactionsTab) {
        backStack.add(Route.PostReactions(post.statusId, tab))
    }

    override fun openPostHistory(statusId: String, index: Int, language: String?) {
        backStack.add(Route.PostHistory(statusId, index, language))
    }

    override fun openComposer(panelDraft: Boolean) {
        backStack.add(Route.Composer(panelDraft))
    }

    override fun openMedia(click: MediaClick) {
        openMediaViewer(MediaViewerArgs.from(click))
    }

    override fun openMediaViewer(args: MediaViewerArgs) {
        backStack.add(Route.MediaViewer(args))
    }

    override fun openSettings() {
        backStack.add(Route.Settings)
    }

    override fun openPersonalPosts(list: PersonalPostList) {
        backStack.add(Route.PersonalPosts(list))
    }

    override fun openFollowRequests() {
        backStack.add(Route.FollowRequests)
    }

    override fun openSearch() {
        backStack.add(Route.Search)
    }

    override fun openRelogin() {
        backStack.add(Route.Relogin)
    }

    override fun back() {
        // 詳細のパネルの画面はパネルが閉じるアニメーションをしてから外す
        if (backStack.lastOrNull()?.opensInPanel() == true && panel.requestBack()) return
        if (backStack.size > 1) backStack.removeLastOrNull() else onExit()
    }
}

/**
 * この画面 (エントリ) の ViewModel。[create] で作る (ViewModelStore は `rememberViewModelStoreNavEntryDecorator` が
 * エントリごとに持つ)。factory はコンポジションごとに作り直さない (使うのは ViewModel を作るときだけ)。
 */
@Composable
private inline fun <reified VM : ViewModel> entryViewModel(crossinline create: () -> VM): VM =
    viewModel<VM>(factory = remember { viewModelFactory { initializer { create() } } })

@Composable
private fun TimelineEntry(
    container: AppContainer,
    account: AccountUiContext,
    showColumnRequests: Flow<ColumnType>,
    onAddAccount: () -> Unit,
) {
    val viewModel = entryViewModel {
        TimelineViewModel(account.account, account.account.settings.loaded, container.pullNotificationPoster)
    }
    // ドロワーのアカウントの切り替え (保存している表示用の情報で描く)
    val stored by container.accountStore.state.collectAsStateWithLifecycle()
    val accountManager = container.accountManager
    val switcher = remember(stored, account) {
        stored.toDrawerAccounts(
            currentKey = account.account.key,
            onSwitch = accountManager::switchTo,
            onAdd = onAddAccount,
        )
    }
    TimelineScreen(
        viewModel = viewModel,
        drafts = account.draftStore,
        accounts = switcher,
        showColumnRequests = showColumnRequests,
    )
}

/** この画面の下書き: 詳細のパネルの中ならパネルのもの、それ以外はアカウントのもの。 */
@Composable
private fun draftsHere(account: AccountUiContext): DraftStore =
    if (LocalInDetailPanel.current) account.panelDraftStore else account.draftStore

/**
 * クイック投稿バーの無い画面からの返信・引用 (ブーストの長押し): 下書き (この画面のもの) の返信先・引用先にして
 * ([start]) 投稿画面で書く。
 */
@Composable
private fun startInComposer(
    account: AccountUiContext,
    navigator: Navigator,
    start: ComposerSession.(Post) -> Unit,
): (Post) -> Unit {
    val inPanel = LocalInDetailPanel.current
    val drafts = draftsHere(account)
    return { post ->
        drafts.open().start(post)
        navigator.openComposer(panelDraft = inPanel)
    }
}

/**
 * ポストの一覧を出す画面 (プロフィール・ハッシュタグ・お気に入り等・検索・通知のまとめの中身) に共通の遷移。
 * [onUserClick] / [onHashtagClick] は画面ごとに「同じプロフィール・同じタグからは遷移しない」にするときに差し替える。
 */
private class PostListNavigation(
    val onBack: () -> Unit,
    val onUserClick: (User) -> Unit,
    val onPostClick: (String) -> Unit,
    val onMediaClick: (MediaClick) -> Unit,
    val onHashtagClick: (String) -> Unit,
    val onReply: (Post) -> Unit,
    val onQuote: (Post) -> Unit,
)

@Composable
private fun postListNavigation(
    account: AccountUiContext,
    navigator: Navigator,
    onUserClick: (User) -> Unit = navigator::openProfile,
    onHashtagClick: (String) -> Unit = navigator::openHashtag,
) = PostListNavigation(
    onBack = navigator::back,
    onUserClick = onUserClick,
    onPostClick = navigator::openPost,
    onMediaClick = navigator::openMedia,
    onHashtagClick = onHashtagClick,
    onReply = startInComposer(account, navigator) { startReply(it) },
    onQuote = startInComposer(account, navigator) { startQuote(it) },
)

@Composable
private fun ProfileEntry(container: AppContainer, account: AccountUiContext, key: Route.Profile, navigator: Navigator) {
    val viewModel = entryViewModel {
        ProfileViewModel(
            account = account.account,
            accountId = key.accountId,
            instanceRepository = container.instanceRepository,
            emojiRepository = container.emojiRepository,
            openUploadSource = container::uploadSource,
            prepareImage = { source, limits ->
                container.imageReencoder.prepare(
                    source,
                    limits,
                    ImagePrepareOptions(compressOversized = true, stripMetadata = false),
                )
            },
        )
    }
    val nav = postListNavigation(
        account,
        navigator,
        // 同じアカウントのポスト (自分の投稿) からは遷移しない
        onUserClick = { user -> if (user.inServerId != key.accountId) navigator.openProfile(user) },
    )
    ProfileScreen(
        viewModel = viewModel,
        onBack = nav.onBack,
        onUserClick = nav.onUserClick,
        onPostClick = nav.onPostClick,
        onMediaClick = nav.onMediaClick,
        onHashtagClick = nav.onHashtagClick,
        onFollowingClick = { navigator.openFollowList(key.accountId, FollowListTab.Following) },
        onFollowersClick = { navigator.openFollowList(key.accountId, FollowListTab.Followers) },
        onOpenImage = navigator::openMediaViewer,
        onReply = nav.onReply,
        onQuote = nav.onQuote,
    )
}

@Composable
private fun FollowListEntry(account: AccountUiContext, key: Route.FollowList, navigator: Navigator) {
    val viewModel = entryViewModel { FollowListViewModel(account.account, key.accountId) }
    FollowListScreen(
        viewModel = viewModel,
        initialTab = key.tab,
        onBack = navigator::back,
        onUserClick = navigator::openProfile,
    )
}

@Composable
private fun HashtagEntry(account: AccountUiContext, key: Route.Hashtag, navigator: Navigator) {
    val viewModel = entryViewModel { HashtagViewModel(account.account, key.name) }
    val nav = postListNavigation(
        account,
        navigator,
        // 同じハッシュタグからは遷移しない
        onHashtagClick = { tag -> if (!tag.equals(key.name, ignoreCase = true)) navigator.openHashtag(tag) },
    )
    HashtagScreen(
        viewModel = viewModel,
        onBack = nav.onBack,
        onUserClick = nav.onUserClick,
        onPostClick = nav.onPostClick,
        onMediaClick = nav.onMediaClick,
        onHashtagClick = nav.onHashtagClick,
        onReply = nav.onReply,
        onQuote = nav.onQuote,
    )
}

@Composable
private fun PersonalPostsEntry(account: AccountUiContext, key: Route.PersonalPosts, navigator: Navigator) {
    val viewModel = entryViewModel { PersonalPostsViewModel(account.account, key.list) }
    val nav = postListNavigation(account, navigator)
    PersonalPostsScreen(
        viewModel = viewModel,
        onBack = nav.onBack,
        onUserClick = nav.onUserClick,
        onPostClick = nav.onPostClick,
        onMediaClick = nav.onMediaClick,
        onHashtagClick = nav.onHashtagClick,
        onReply = nav.onReply,
        onQuote = nav.onQuote,
    )
}

@Composable
private fun SearchEntry(account: AccountUiContext, navigator: Navigator) {
    val viewModel = entryViewModel { SearchViewModel(account.account) }
    val nav = postListNavigation(account, navigator)
    SearchScreen(
        viewModel = viewModel,
        onBack = nav.onBack,
        onUserClick = nav.onUserClick,
        onPostClick = nav.onPostClick,
        onMediaClick = nav.onMediaClick,
        onHashtagClick = nav.onHashtagClick,
        onReply = nav.onReply,
        onQuote = nav.onQuote,
    )
}

@Composable
private fun FollowRequestsEntry(account: AccountUiContext, navigator: Navigator) {
    val viewModel = entryViewModel { FollowRequestsViewModel(account.account) }
    FollowRequestsScreen(viewModel = viewModel, onBack = navigator::back, onUserClick = navigator::openProfile)
}

@Composable
private fun AccountReactionsEntry(
    account: AccountUiContext,
    key: Route.AccountReactions,
    navigator: Navigator,
) {
    val viewModel = entryViewModel {
        AccountReactionsViewModel(
            account = account.account,
            accountId = key.accountId,
            type = key.type,
            statusIds = key.statusIds,
        )
    }
    val nav = postListNavigation(account, navigator)
    AccountReactionsScreen(
        viewModel = viewModel,
        onBack = nav.onBack,
        onUserClick = nav.onUserClick,
        onPostClick = nav.onPostClick,
        onMediaClick = nav.onMediaClick,
        onHashtagClick = nav.onHashtagClick,
        onReply = nav.onReply,
        onQuote = nav.onQuote,
    )
}

@Composable
private fun PostEntry(account: AccountUiContext, key: Route.Post, navigator: Navigator) {
    val viewModel = entryViewModel { PostViewModel(account = account.account, statusId = key.statusId) }
    PostScreen(
        viewModel = viewModel,
        drafts = draftsHere(account),
        onBack = navigator::back,
        onUserClick = navigator::openProfile,
        onPostClick = { id -> if (id != key.statusId) navigator.openPost(id) },
        onMediaClick = navigator::openMedia,
        onHashtagClick = navigator::openHashtag,
        onReactionCountClick = { post, type ->
            val tab = if (type == PostActionType.Boost) PostReactionsTab.Boosts else PostReactionsTab.Favourites
            navigator.openPostReactions(post, tab)
        },
        onHistoryClick = navigator::openPostHistory,
    )
}

@Composable
private fun PostHistoryEntry(account: AccountUiContext, key: Route.PostHistory, navigator: Navigator) {
    val viewModel = entryViewModel { PostHistoryViewModel(account.account, key.statusId) }
    PostHistoryScreen(
        viewModel = viewModel,
        statusId = key.statusId,
        initialIndex = key.index,
        onBack = navigator::back,
        onUserClick = navigator::openProfile,
        onMediaClick = navigator::openMedia,
        onHashtagClick = navigator::openHashtag,
        language = key.language,
    )
}

@Composable
private fun PostReactionsEntry(account: AccountUiContext, key: Route.PostReactions, navigator: Navigator) {
    val viewModel = entryViewModel { PostReactionsViewModel(account.account, key.statusId) }
    PostReactionsScreen(
        viewModel = viewModel,
        initialTab = key.tab,
        onBack = navigator::back,
        onUserClick = navigator::openProfile,
    )
}

/** 共有された URL を開く途中の画面。引けたら行き先の画面に置き換える ([onResolved])。 */
@Composable
private fun OpenLinkEntry(
    account: AccountUiContext,
    key: Route.OpenLink,
    navigator: Navigator,
    onResolved: (Route) -> Unit,
) {
    val viewModel = entryViewModel { OpenLinkViewModel(account.account, key.query) }
    OpenLinkScreen(viewModel = viewModel, onBack = navigator::back, onResolved = onResolved)
}

/** 投稿画面 (単独)。投稿できたら閉じる。閉じても下書きは残す。 */
@Composable
private fun ComposerEntry(account: AccountUiContext, key: Route.Composer, navigator: Navigator) {
    val drafts = if (key.panelDraft) account.panelDraftStore else account.draftStore
    val draft by drafts.current.collectAsStateWithLifecycle()
    LaunchedEffect(drafts) {
        drafts.published.collect { navigator.back() }
    }
    draft?.let {
        ComposerScreen(
            session = it,
            onClose = navigator::back,
            onFinish = {
                drafts.finish()
                navigator.back()
            },
            keepDraftOnClose = true,
        )
    }
}

/**
 * 設定のページ。「アカウントの設定」のページは [account] (この NavHost のアカウント) の設定を、それ以外は端末共通の設定を
 * 読み書きする。
 */
private fun EntryProviderScope<NavKey>.settingsEntries(
    container: AppContainer,
    account: AccountUiContext?,
    navigator: Navigator,
    navigate: (Route) -> Unit,
) {
    val update = container.deviceSettings::launchUpdate
    entry<Route.Settings> {
        // 表示用の情報は fetchMe で変わるので一覧から引く
        val stored by container.accountStore.state.collectAsStateWithLifecycle()
        SettingsTopPage(
            account = account?.let { stored.find(it.account.key)?.label },
            translationAvailable = container.postTranslations != null,
            onNavigate = navigate,
            onLogout = { account?.let { container.accountManager.logout(it.account.key) } },
            onRelogin = { navigate(Route.Relogin) },
            onBack = navigator::back,
        )
    }
    entry<Route.SettingsDisplay> {
        WithDeviceSettings(container) { DisplaySettingsPage(it.display, update, onNavigate = navigate, onBack = navigator::back) }
    }
    entry<Route.SettingsAnimation> {
        WithDeviceSettings(container) { AnimationSettingsPage(it.display, update, onBack = navigator::back) }
    }
    entry<Route.SettingsTimelines> {
        WithAccountSettings(account) { settings, updateAccount ->
            TimelineSettingsPage(settings, updateAccount, onBack = navigator::back)
        }
    }
    entry<Route.SettingsNotifications> {
        WithAccountSettings(account) { settings, updateAccount ->
            WithDeviceSettings(container) { device ->
                NotificationSettingsPage(
                    settings = settings,
                    update = updateAccount,
                    interval = device.notificationCheckInterval,
                    updateInterval = { interval -> update { it.copy(notificationCheckInterval = interval) } },
                    onBack = navigator::back,
                )
            }
        }
    }
    entry<Route.SettingsPostMenu> {
        WithDeviceSettings(container) { PostMenuSettingsPage(it.hiddenPostMenuItems, update, onBack = navigator::back) }
    }
    entry<Route.SettingsPosting> {
        WithAccountSettings(account) { settings, updateAccount ->
            PostingSettingsPage(settings, updateAccount, onBack = navigator::back)
        }
    }
    entry<Route.SettingsConfirmations> {
        WithDeviceSettings(container) { ConfirmationSettingsPage(it.confirmations, update, onBack = navigator::back) }
    }
    entry<Route.SettingsExperimental> {
        WithDeviceSettings(container) {
            ExperimentalSettingsPage(
                translationAvailable = container.postTranslations != null,
                settings = it,
                update = update,
                onNavigate = navigate,
                onBack = navigator::back,
            )
        }
    }
    entry<Route.SettingsUnknownMedia> {
        WithDeviceSettings(container) { UnknownMediaSettingsPage(it.unknownMedia, update, onBack = navigator::back) }
    }
    entry<Route.SettingsTranslation> {
        val translations = container.postTranslations
        if (translations == null) {
            LaunchedEffect(Unit) { navigator.back() }
        } else {
            WithDeviceSettings(container) { TranslationSettingsPage(it.translation, translations, update, onBack = navigator::back) }
        }
    }
    entry<Route.SettingsLicenses> {
        LicensesPage(container.licenseRepository, onOpen = { navigate(Route.SettingsLicense(it)) }, onBack = navigator::back)
    }
    entry<Route.SettingsLicense> { key ->
        LicenseDetailPage(container.licenseRepository, key.id, onBack = navigator::back)
    }
}

/**
 * 今の端末共通の設定で [content] を描く。設定はエントリの中で読む: `NavDisplay` は積まれたエントリ (中身のラムダごと) を
 * 使い回すので、`entryProvider` の外で読んだ値を渡すと、開いたときの値のまま変わらない。
 */
@Composable
private fun WithDeviceSettings(container: AppContainer, content: @Composable (DeviceSettings) -> Unit) {
    val settings by container.deviceSettings.settings.collectAsStateWithLifecycle()
    content(settings ?: DeviceSettings())
}

/**
 * [account] の設定と、それを変える関数で [content] を描く ([WithDeviceSettings] と同じくエントリの中で読む)。
 * ログアウト中・読み込み前は何も出さない。
 */
@Composable
private fun WithAccountSettings(
    account: AccountUiContext?,
    content: @Composable (AccountSettings, UpdateAccountSettings) -> Unit,
) {
    val store = account?.account?.settings ?: return
    val settings by store.settings.collectAsStateWithLifecycle()
    settings?.let { content(it, store::launchUpdate) }
}
