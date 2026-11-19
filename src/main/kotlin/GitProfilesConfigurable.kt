package io.github.grigala

import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.options.BoundSearchableConfigurable
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogPanel
import com.intellij.ui.CollectionListModel
import com.intellij.ui.ToolbarDecorator
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.Align
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.listCellRenderer.textListCellRenderer
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Font
import javax.swing.DefaultComboBoxModel
import javax.swing.JComboBox
import javax.swing.JPanel
import javax.swing.ListSelectionModel
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

/**
 * Settings | Tools | Git Config Profiles.
 * Top: the profile used by the current project. Bottom: the (application-wide) list of profiles.
 */
class GitProfilesConfigurable(private val project: Project) : BoundSearchableConfigurable(
    MessageBundle.message("settings.displayName"), "", "GitConfigDoneRight.Profiles"
) {
    /** Editable copies; written back on apply(). */
    private val listModel = CollectionListModel<GitProfile>()
    private val profileList = JBList(listModel).apply {
        selectionMode = ListSelectionModel.SINGLE_SELECTION
        emptyText.text = MessageBundle.message("settings.profiles.empty")
    }
    private val nameField = JBTextField()
    private val contentArea = JBTextArea(18, 60).apply {
        font = Font(EditorColorsManager.getInstance().globalScheme.editorFontName, Font.PLAIN, font.size)
        tabSize = 4
    }
    private val projectCombo = JComboBox<GitProfile?>().apply {
        renderer = textListCellRenderer(MessageBundle.message("profile.none")) { it?.toString() }
    }
    private var selectedProjectProfileId: String? = null
    private var updatingFields = false

    override fun createPanel(): DialogPanel {
        profileList.addListSelectionListener { if (!it.valueIsAdjusting) showSelected() }
        nameField.document.addDocumentListener(onChange { current()?.name = nameField.text; profileList.repaint(); refreshCombo() })
        contentArea.document.addDocumentListener(onChange { current()?.content = contentArea.text })
        projectCombo.addActionListener { if (!updatingFields) selectedProjectProfileId = (projectCombo.selectedItem as GitProfile?)?.id }

        val listPanel = ToolbarDecorator.createDecorator(profileList)
            .setAddAction {
                val profile = GitProfile(name = MessageBundle.message("profile.new.name"), content = GitProfile.TEMPLATE)
                listModel.add(profile)
                profileList.selectedIndex = listModel.size - 1
                refreshCombo()
                nameField.requestFocusInWindow()
                nameField.selectAll()
            }
            .setRemoveAction {
                val index = profileList.selectedIndex
                if (index >= 0) {
                    listModel.remove(index)
                    profileList.selectedIndex = minOf(index, listModel.size - 1)
                    refreshCombo()
                }
            }
            .disableUpDownActions()
            .createPanel()
            .apply { preferredSize = JBUI.size(200, 300) }

        val detailsPanel = panel {
            row(MessageBundle.message("settings.profile.name")) { cell(nameField).align(AlignX.FILL) }
            row {
                cell(JBScrollPane(contentArea)).align(Align.FILL)
                    .label(MessageBundle.message("settings.profile.content"), com.intellij.ui.dsl.builder.LabelPosition.TOP)
                    .comment(MessageBundle.message("settings.profile.content.comment", GitProfileFiles.gitPath(GitProfileFiles.DEFAULT.profilesDir)))
            }.resizableRow()
        }

        val masterDetail = JPanel(BorderLayout(JBUI.scale(8), 0)).apply {
            add(listPanel, BorderLayout.WEST)
            add(detailsPanel, BorderLayout.CENTER)
        }

        return panel {
            group(MessageBundle.message("settings.project.group", project.name)) {
                row(MessageBundle.message("settings.project.profile")) { cell(projectCombo).align(AlignX.FILL) }
                    .rowComment(MessageBundle.message("settings.project.comment"))
            }
            group(MessageBundle.message("settings.profiles.group")) {
                row { cell(masterDetail).align(Align.FILL) }.resizableRow()
            }.resizableRow()
        }
    }

    private fun current(): GitProfile? = if (updatingFields) null else profileList.selectedValue

    private fun showSelected() {
        val profile = profileList.selectedValue
        updatingFields = true
        try {
            nameField.text = profile?.name.orEmpty()
            contentArea.text = profile?.content.orEmpty()
            contentArea.caretPosition = 0
            nameField.isEnabled = profile != null
            contentArea.isEnabled = profile != null
        } finally {
            updatingFields = false
        }
    }

    private fun refreshCombo() {
        updatingFields = true
        try {
            val items = listOf<GitProfile?>(null) + listModel.items
            projectCombo.model = DefaultComboBoxModel(items.toTypedArray())
            projectCombo.selectedItem = items.firstOrNull { it?.id == selectedProjectProfileId }
            if (listModel.items.none { it.id == selectedProjectProfileId }) selectedProjectProfileId = null
        } finally {
            updatingFields = false
        }
        projectCombo.repaint()
    }

    override fun isModified(): Boolean =
        listModel.items != GitProfilesSettings.getInstance().profiles ||
                selectedProjectProfileId != ProjectGitProfileSettings.getInstance(project).profile?.id

    override fun apply() {
        GitProfilesSettings.getInstance().profiles = listModel.items
        ProjectGitProfileSettings.getInstance(project).profileId = selectedProjectProfileId
        GitProfileApplier.profilesChanged()
    }

    override fun reset() {
        listModel.replaceAll(GitProfilesSettings.getInstance().profiles)
        selectedProjectProfileId = ProjectGitProfileSettings.getInstance(project).profile?.id
        refreshCombo()
        profileList.selectedIndex = if (listModel.isEmpty) -1 else 0
        showSelected()
    }

    private fun onChange(block: () -> Unit) = object : DocumentListener {
        override fun insertUpdate(e: DocumentEvent) = block()
        override fun removeUpdate(e: DocumentEvent) = block()
        override fun changedUpdate(e: DocumentEvent) = block()
    }
}
