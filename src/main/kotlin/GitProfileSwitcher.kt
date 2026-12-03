package io.github.grigala

import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.keymap.KeymapUtil
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.ListPopup
import com.intellij.openapi.ui.popup.ListSeparator
import com.intellij.openapi.ui.popup.PopupStep
import com.intellij.openapi.ui.popup.util.BaseListPopupStep
import com.intellij.openapi.wm.StatusBar
import com.intellij.openapi.wm.StatusBarWidget
import com.intellij.openapi.wm.StatusBarWidgetFactory
import git4idea.repo.GitRepositoryManager
import javax.swing.Icon

object GitProfilePopup {
    private sealed interface Item
    private data class Pick(val profile: GitProfile?) : Item
    private data object Configure : Item

    fun create(project: Project): ListPopup {
        val current = ProjectGitProfileSettings.getInstance(project).profile
        val items: List<Item> = listOf(Pick(null)) + GitProfilesSettings.getInstance().profiles.map(::Pick) + Configure

        val step = object : BaseListPopupStep<Item>(MessageBundle.message("popup.title"), items) {
            override fun getTextFor(value: Item) = when (value) {
                is Pick -> value.profile?.name ?: MessageBundle.message("profile.none")
                Configure -> MessageBundle.message("popup.configure")
            }

            override fun getIconFor(value: Item): Icon? = when {
                value is Pick && value.profile?.id == current?.id -> AllIcons.Actions.Checked
                value == Configure -> AllIcons.General.Settings
                else -> null
            }

            override fun getSeparatorAbove(value: Item) = if (value == Configure) ListSeparator() else null

            override fun onChosen(selectedValue: Item, finalChoice: Boolean): PopupStep<*>? = doFinalStep {
                when (selectedValue) {
                    is Pick -> GitProfileApplier.getInstance(project).select(selectedValue.profile)
                    Configure -> ShowSettingsUtil.getInstance().showSettingsDialog(project, GitProfilesConfigurable::class.java)
                }
            }

            override fun isSpeedSearchEnabled() = true
        }
        return JBPopupFactory.getInstance().createListPopup(step)
    }
}

/** Opens the profile popup; bound to Ctrl+Alt+Shift+` (⌃⌥⇧` on macOS) in plugin.xml. */
class SwitchGitProfileAction : DumbAwareAction() {
    companion object {
        const val ID = "GitConfigDoneRight.Switch"
    }

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        GitProfilePopup.create(project).showCenteredInCurrentWindow(project)
    }

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabledAndVisible = e.project != null
    }

    override fun getActionUpdateThread() = ActionUpdateThread.BGT
}

class GitProfileStatusBarWidgetFactory : StatusBarWidgetFactory {
    override fun getId() = ID
    override fun getDisplayName() = MessageBundle.message("widget.name")
    override fun createWidget(project: Project): StatusBarWidget = GitProfileStatusBarWidget(project)

    companion object {
        const val ID = "GitConfigDoneRight.Profile"
    }
}

private class GitProfileStatusBarWidget(private val project: Project) : StatusBarWidget,
    StatusBarWidget.MultipleTextValuesPresentation {
    private var statusBar: StatusBar? = null

    override fun ID() = GitProfileStatusBarWidgetFactory.ID
    override fun install(statusBar: StatusBar) {
        this.statusBar = statusBar
    }

    override fun getPresentation() = this

    override fun getSelectedValue(): String {
        val profile = ProjectGitProfileSettings.getInstance(project).profile
        return profile?.name ?: MessageBundle.message("profile.none")
    }

    override fun getTooltipText(): String {
        val profile = ProjectGitProfileSettings.getInstance(project).profile
        val text = if (profile == null) {
            MessageBundle.message("widget.tooltip.none")
        } else {
            MessageBundle.message("widget.tooltip", profile.name, GitRepositoryManager.getInstance(project).repositories.size)
        }
        val shortcut = KeymapUtil.getFirstKeyboardShortcutText(SwitchGitProfileAction.ID)
        return if (shortcut.isEmpty()) text else MessageBundle.message("widget.tooltip.shortcut", text, shortcut)
    }

    override fun getIcon(): Icon = AllIcons.General.Vcs

    override fun getPopup() = GitProfilePopup.create(project)
}
