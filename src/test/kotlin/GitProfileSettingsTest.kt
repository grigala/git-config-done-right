package io.github.grigala

import com.intellij.util.xmlb.XmlSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitProfileSettingsTest {
    @Test
    fun `profiles survive a save and load round trip`() {
        val settings = GitProfilesSettings()
        settings.profiles = listOf(
            GitProfile(name = "Work GitLab", content = "[user]\n\temail = me@work.com\n# comment <&> \"quotes\""),
            GitProfile(name = "Private", content = ""),
        )

        val xml = XmlSerializer.serialize(settings.state)
        val loaded = GitProfilesSettings().apply { loadState(XmlSerializer.deserialize(xml, GitProfilesSettings.State::class.java)) }

        assertEquals(settings.profiles, loaded.profiles)
    }

    @Test
    fun `settings hand out copies so editing them does not change stored state`() {
        val settings = GitProfilesSettings()
        settings.profiles = listOf(GitProfile(name = "Work"))

        settings.profiles.first().name = "Changed"
        settings.find(settings.profiles.first().id)!!.name = "Changed"

        assertEquals("Work", settings.profiles.first().name)
    }

    @Test
    fun `find returns null for unknown or missing ids`() {
        val settings = GitProfilesSettings()
        settings.profiles = listOf(GitProfile(name = "Work"))
        assertNull(settings.find(null))
        assertNull(settings.find("deleted-profile-id"))
    }

    @Test
    fun `selected profile id round trips`() {
        val state = ProjectGitProfileSettings.State().apply { profileId = "abc" }
        val xml = XmlSerializer.serialize(state)
        assertEquals("abc", XmlSerializer.deserialize(xml, ProjectGitProfileSettings.State::class.java).profileId)
    }
}
