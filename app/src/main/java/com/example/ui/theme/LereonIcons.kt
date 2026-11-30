package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal inline fun lereonIcon(
    name: String,
    autoMirror: Boolean = false,
    block: ImageVector.Builder.() -> Unit
): ImageVector = ImageVector.Builder(
    name = name,
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
    autoMirror = autoMirror
).apply(block).build()

internal inline fun ImageVector.Builder.mPath(
    fillAlpha: Float = 1f,
    fillType: PathFillType = PathFillType.NonZero,
    block: PathBuilder.() -> Unit
) = path(
    fill = SolidColor(Color.Black),
    fillAlpha = fillAlpha,
    pathFillType = fillType,
    stroke = null,
    strokeLineWidth = 1f,
    strokeLineCap = StrokeCap.Butt,
    strokeLineJoin = StrokeJoin.Bevel,
    strokeLineMiter = 1f,
    pathBuilder = block
)

/**
 * Lightweight bundled Material icons containing only the 59 extended icons used by
 * Lereon Studio, eliminating the ~40MB material-icons-extended library overhead.
 */
object LereonIcons {
    val AdminPanelSettings: ImageVector by lazy { buildAdminPanelSettingsIcon() }
    val Archive: ImageVector by lazy { buildArchiveIcon() }
    val AutoAwesome: ImageVector by lazy { buildAutoAwesomeIcon() }
    val Bolt: ImageVector by lazy { buildBoltIcon() }
    val Campaign: ImageVector by lazy { buildCampaignIcon() }
    val CheckCircleOutline: ImageVector by lazy { buildCheckCircleOutlineIcon() }
    val ChevronRight: ImageVector by lazy { buildChevronRightIcon() }
    val CloudDone: ImageVector by lazy { buildCloudDoneIcon() }
    val CloudDownload: ImageVector by lazy { buildCloudDownloadIcon() }
    val CloudOff: ImageVector by lazy { buildCloudOffIcon() }
    val CloudSync: ImageVector by lazy { buildCloudSyncIcon() }
    val CloudUpload: ImageVector by lazy { buildCloudUploadIcon() }
    val Code: ImageVector by lazy { buildCodeIcon() }
    val Commit: ImageVector by lazy { buildCommitIcon() }
    val ContentCopy: ImageVector by lazy { buildContentCopyIcon() }
    val CreateNewFolder: ImageVector by lazy { buildCreateNewFolderIcon() }
    val Dashboard: ImageVector by lazy { buildDashboardIcon() }
    val DashboardCustomize: ImageVector by lazy { buildDashboardCustomizeIcon() }
    val DeleteForever: ImageVector by lazy { buildDeleteForeverIcon() }
    val DeleteOutline: ImageVector by lazy { buildDeleteOutlineIcon() }
    val Description: ImageVector by lazy { buildDescriptionIcon() }
    val Difference: ImageVector by lazy { buildDifferenceIcon() }
    val ExpandLess: ImageVector by lazy { buildExpandLessIcon() }
    val ExpandMore: ImageVector by lazy { buildExpandMoreIcon() }
    val FileDownload: ImageVector by lazy { buildFileDownloadIcon() }
    val FindInPage: ImageVector by lazy { buildFindInPageIcon() }
    val FindReplace: ImageVector by lazy { buildFindReplaceIcon() }
    val Folder: ImageVector by lazy { buildFolderIcon() }
    val FolderCopy: ImageVector by lazy { buildFolderCopyIcon() }
    val FolderOpen: ImageVector by lazy { buildFolderOpenIcon() }
    val FolderShared: ImageVector by lazy { buildFolderSharedIcon() }
    val FormatListNumbered: ImageVector by lazy { buildFormatListNumberedIcon() }
    val HelpOutline: ImageVector by lazy { buildHelpOutlineIcon() }
    val History: ImageVector by lazy { buildHistoryIcon() }
    val Hub: ImageVector by lazy { buildHubIcon() }
    val Input: ImageVector by lazy { buildInputIcon() }
    val LockReset: ImageVector by lazy { buildLockResetIcon() }
    val Login: ImageVector by lazy { buildLoginIcon() }
    val ManageSearch: ImageVector by lazy { buildManageSearchIcon() }
    val Mic: ImageVector by lazy { buildMicIcon() }
    val NoteAdd: ImageVector by lazy { buildNoteAddIcon() }
    val NotificationsActive: ImageVector by lazy { buildNotificationsActiveIcon() }
    val Public: ImageVector by lazy { buildPublicIcon() }
    val Remove: ImageVector by lazy { buildRemoveIcon() }
    val Save: ImageVector by lazy { buildSaveIcon() }
    val Security: ImageVector by lazy { buildSecurityIcon() }
    val SmartToy: ImageVector by lazy { buildSmartToyIcon() }
    val Stop: ImageVector by lazy { buildStopIcon() }
    val SupportAgent: ImageVector by lazy { buildSupportAgentIcon() }
    val Sync: ImageVector by lazy { buildSyncIcon() }
    val Terminal: ImageVector by lazy { buildTerminalIcon() }
    val Tune: ImageVector by lazy { buildTuneIcon() }
    val Undo: ImageVector by lazy { buildUndoIcon() }
    val UnfoldLess: ImageVector by lazy { buildUnfoldLessIcon() }
    val UnfoldMore: ImageVector by lazy { buildUnfoldMoreIcon() }
    val VerifiedUser: ImageVector by lazy { buildVerifiedUserIcon() }
    val Visibility: ImageVector by lazy { buildVisibilityIcon() }
    val VisibilityOff: ImageVector by lazy { buildVisibilityOffIcon() }
    val WrapText: ImageVector by lazy { buildWrapTextIcon() }
}
