package com.pico.agentmonitor

import com.pico.agentmonitor.data.AgentKind
import com.pico.agentmonitor.data.LanMonitorClient
import com.pico.agentmonitor.data.MonitorJsonParser
import com.pico.agentmonitor.data.MonitorStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MonitorParsingTest {
    @Test
    fun parseSnapshot_parsesAllThreeStatesHostAndLastPrompt() {
        val raw = """
            {
              "generatedAtMs": 1800000000000,
              "hostName": "Aprilies",
              "hostAddress": "192.168.1.30",
              "summary": {
                "runningCount": 1,
                "needsInputCount": 1,
                "unreadCompletedCount": 1,
                "totalMonitored": 3
              },
              "items": [
                {
                  "key": "dsh:session-q",
                  "agent": "dsh",
                  "conversationId": "session-q",
                  "title": "部署前参数确认",
                  "summary": "等待回答",
                  "lastUserPrompt": "请帮我配置生产环境参数",
                  "hostName": "Aprilies",
                  "hostAddress": "192.168.1.30",
                  "workspace": "vibecoding",
                  "model": "deepseek-v4.1-flash",
                  "turnCount": 2,
                  "status": "NEEDS_INPUT",
                  "completionToken": "NEEDS_INPUT:2:1800000002000",
                  "updatedAtMs": 1800000002000,
                  "startedAtMs": null,
                  "source": "session-projcache"
                },
                {
                  "key": "dsh:session-1",
                  "agent": "dsh",
                  "conversationId": "session-1",
                  "title": "重构网络层",
                  "summary": "任务完成",
                  "lastUserPrompt": "帮我重构网络层单测",
                  "hostName": "Aprilies",
                  "hostAddress": "192.168.1.30",
                  "workspace": "vibecoding",
                  "model": "deepseek-v4.1-flash",
                  "turnCount": 4,
                  "status": "COMPLETED_UNREAD",
                  "completionToken": "COMPLETED:4:1800000000000",
                  "updatedAtMs": 1800000000000,
                  "startedAtMs": null,
                  "source": "session-projcache"
                },
                {
                  "key": "antigravity:conv-2",
                  "agent": "antigravity",
                  "conversationId": "conv-2",
                  "title": "编译 Spatial APK",
                  "summary": "正在执行 Gradle",
                  "lastUserPrompt": "做一个透明背景缩小版",
                  "hostName": "Aprilies",
                  "hostAddress": "192.168.1.30",
                  "workspace": "pico space pro",
                  "model": "Antigravity",
                  "turnCount": 2,
                  "status": "RUNNING",
                  "completionToken": "RUNNING:2:1800000001000",
                  "updatedAtMs": 1800000001000,
                  "startedAtMs": 1799999990000,
                  "source": "connect-api"
                }
              ]
            }
        """.trimIndent()

        val snapshot = MonitorJsonParser.parseSnapshot(raw)
        assertEquals(1, snapshot.summary.runningCount)
        assertEquals(1, snapshot.summary.needsInputCount)
        assertEquals(1, snapshot.summary.unreadCompletedCount)
        assertEquals(3, snapshot.items.size)

        assertEquals(MonitorStatus.NEEDS_INPUT, snapshot.items[0].status)
        assertEquals("请帮我配置生产环境参数", snapshot.items[0].lastUserPrompt)
        assertEquals("Aprilies (192.168.1.30)", snapshot.items[0].hostDisplay())

        assertEquals(AgentKind.DSH, snapshot.items[1].agent)
        assertEquals(MonitorStatus.COMPLETED_UNREAD, snapshot.items[1].status)

        assertEquals(AgentKind.ANTIGRAVITY, snapshot.items[2].agent)
        assertEquals(MonitorStatus.RUNNING, snapshot.items[2].status)
    }

    @Test
    fun parseDiscoveryBeacon_validAndInvalidService() {
        val valid = """{"service":"pico-agent-monitor","hostname":"DEV-PC","port":7890,"addresses":["192.168.1.50"],"tokenRequired":false,"runningCount":1,"unreadCompletedCount":2}"""
        val host = MonitorJsonParser.parseDiscoveryBeacon(valid, "192.168.1.50", 1000L)
        assertNotNull(host)
        assertEquals("http://192.168.1.50:7890", host?.baseUrl)
        assertEquals("DEV-PC", host?.hostname)
        assertEquals(2, host?.unreadCompletedCount)

        val other = """{"service":"other-service","port":8080}"""
        assertNull(MonitorJsonParser.parseDiscoveryBeacon(other, "192.168.1.50", 1000L))
    }

    @Test
    fun normalizeBaseUrl_addsSchemeAndStripsTrailingSlash() {
        assertEquals("http://192.168.1.20:7890", LanMonitorClient.normalizeBaseUrl("192.168.1.20:7890/"))
        assertEquals("http://192.168.1.20:7890", LanMonitorClient.normalizeBaseUrl("http://192.168.1.20:7890///"))
        assertEquals("", LanMonitorClient.normalizeBaseUrl("   "))
    }
}
