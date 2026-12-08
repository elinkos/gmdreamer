package com.example

import com.example.platform.ai.AiChannelCodec
import com.example.platform.ai.AiChannelProfile
import com.example.platform.ai.AiEndpointValidator
import com.example.platform.ai.AiJsonExtractor
import com.example.platform.ai.AiProtocol
import com.example.platform.ai.BuiltInGameSkills
import com.example.platform.ai.GameSkill
import com.example.platform.ai.GameSkillCategory
import com.example.platform.ai.GameSkillCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiChannelConfigTest {

    @Test
    fun jsonExtractorHandlesThinkTagsMarkdownFencesAndNestedLuaBraces() {
        val raw = """
            <think>
            Let me write the Lua script inside a JSON object with nested { } tables.
            </think>
            Here is your tool call:
            ```json
            {
              "thought": "写入新版关卡脚本",
              "tool": "write_code",
              "code": "local M = { hp = 10 }\nfunction init(self)\n  self.cfg = { speed = 200 }\nend"
            }
            ```
        """.trimIndent()

        val parsed = AiJsonExtractor.extractJsonObject(raw)
        assertNotNull("Expected JSON extracted cleanly", parsed)
        assertEquals("write_code", parsed!!.optString("tool"))
        assertTrue(parsed.optString("code").contains("local M = { hp = 10 }"))
    }

    @Test
    fun endpointValidatorEnforcesHttpsAndBlocksMetadataAddresses() {
        assertTrue(AiEndpointValidator.validateBaseUrl("https://api.deepseek.com/v1/").isSuccess)
        assertEquals(
            "https://api.deepseek.com/v1",
            AiEndpointValidator.validateBaseUrl("https://api.deepseek.com/v1/").getOrNull()
        )
        assertTrue(AiEndpointValidator.validateBaseUrl("http://192.168.1.20:11434/v1").isSuccess)
        assertTrue(AiEndpointValidator.validateBaseUrl("http://localhost:11434/v1").isSuccess)

        assertFalse(AiEndpointValidator.validateBaseUrl("http://api.openai.com/v1").isSuccess)
        assertFalse(AiEndpointValidator.validateBaseUrl("http://169.254.169.254/latest/meta-data").isSuccess)
        assertFalse(AiEndpointValidator.validateBaseUrl("https://metadata.google.internal/v1").isSuccess)
        assertFalse(AiEndpointValidator.validateBaseUrl("javascript:alert(1)").isSuccess)
        assertFalse(AiEndpointValidator.validateBaseUrl("file:///etc/passwd").isSuccess)
    }

    @Test
    fun channelCodecRoundTripsCustomChannelsAndSkipsBuiltIn() {
        val deepseek = AiChannelProfile(
            id = "ch_ds",
            name = "DeepSeek 主力",
            protocol = AiProtocol.OPENAI_COMPATIBLE,
            baseUrl = "https://api.deepseek.com/v1",
            apiKey = "sk-test-1234567890",
            modelName = "deepseek-chat"
        )
        val claude = AiChannelProfile(
            id = "ch_claude",
            name = "Claude 专线",
            protocol = AiProtocol.ANTHROPIC_NATIVE,
            baseUrl = "https://api.anthropic.com/v1",
            apiKey = "sk-ant-abcdef1234",
            modelName = "claude-sonnet-4-20250514"
        )

        val encoded = AiChannelCodec.encodeChannels(listOf(AiChannelProfile.BuiltInFirebase, deepseek, claude))
        val decoded = AiChannelCodec.decodeChannels(encoded)

        assertEquals(2, decoded.size)
        assertEquals("ch_ds", decoded[0].id)
        assertEquals(AiProtocol.OPENAI_COMPATIBLE, decoded[0].protocol)
        assertEquals("deepseek-chat", decoded[0].modelName)
        assertEquals("ch_claude", decoded[1].id)
        assertEquals(AiProtocol.ANTHROPIC_NATIVE, decoded[1].protocol)
        assertTrue(decoded[0].maskedApiKey.contains("••••"))
    }

    @Test
    fun builtInGameSkillsAndCustomCodecWorkCorrectly() {
        assertEquals(8, BuiltInGameSkills.all.size)
        assertEquals(8, BuiltInGameSkills.all.map { it.id }.toSet().size)
        assertTrue(BuiltInGameSkills.all.all { it.promptInstructions.isNotBlank() })

        val custom = GameSkill(
            id = "skill_custom_card",
            name = "回合制卡牌规范",
            shortLabel = "卡牌规则",
            summary = "抽牌弃牌堆与费用结算",
            category = GameSkillCategory.CUSTOM,
            promptInstructions = "Maintain draw_pile, hand, discard_pile tables and shuffle on empty.",
            isBuiltIn = false
        )
        val encoded = GameSkillCodec.encodeCustomSkills(BuiltInGameSkills.all + custom)
        val decoded = GameSkillCodec.decodeCustomSkills(encoded)
        assertEquals(1, decoded.size)
        assertEquals("skill_custom_card", decoded[0].id)
        assertEquals("卡牌规则", decoded[0].shortLabel)

        val enabledEncoded = GameSkillCodec.encodeEnabledIds(setOf(BuiltInGameSkills.ID_PLATFORMER, custom.id))
        val enabledDecoded = GameSkillCodec.decodeEnabledIds(enabledEncoded)
        assertEquals(setOf(BuiltInGameSkills.ID_PLATFORMER, custom.id), enabledDecoded)

        val promptSection = GameSkillCodec.buildActiveSkillsPromptSection(listOf(BuiltInGameSkills.all.first(), custom))
        assertTrue(promptSection.contains("ACTIVE GAME DEV SKILLS"))
        assertTrue(promptSection.contains("打击感与演出"))
        assertTrue(promptSection.contains("回合制卡牌规范"))
        assertEquals("", GameSkillCodec.buildActiveSkillsPromptSection(emptyList()))
    }
}
