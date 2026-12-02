package com.ecds.deploy.ssh

import org.junit.Assert.assertEquals
import org.junit.Test

class SshClientTest {

    @Test
    fun `keeps command unchanged without working directory`() {
        assertEquals(
            "pkill -f app",
            buildRemoteCommand("pkill -f app", null)
        )
    }

    @Test
    fun `adds sh for a plain shell script`() {
        assertEquals(
            "cd '/opt/app' && sh start.sh --profile test",
            buildRemoteCommand("start.sh --profile test", "/opt/app")
        )
    }

    @Test
    fun `preserves shell operators after a plain script`() {
        assertEquals(
            "cd '/opt/app' && sh start.sh && echo started",
            buildRemoteCommand("start.sh && echo started", "/opt/app")
        )
    }

    @Test
    fun `does not add sh to explicitly pathed scripts`() {
        assertEquals(
            "cd '/opt/app' && ./start.sh",
            buildRemoteCommand("./start.sh", "/opt/app")
        )
        assertEquals(
            "cd '/opt/app' && /opt/scripts/start.sh",
            buildRemoteCommand("/opt/scripts/start.sh", "/opt/app")
        )
        assertEquals(
            "cd '/opt/app' && ~/start.sh",
            buildRemoteCommand("~/start.sh", "/opt/app")
        )
    }

    @Test
    fun `does not treat ordinary commands as scripts`() {
        assertEquals(
            "cd '/opt/app' && pkill -f app",
            buildRemoteCommand("pkill -f app", "/opt/app")
        )
        assertEquals(
            "cd '/opt/app' && systemctl restart app",
            buildRemoteCommand("systemctl restart app", "/opt/app")
        )
        assertEquals(
            "cd '/opt/app' && sh start.sh",
            buildRemoteCommand("sh start.sh", "/opt/app")
        )
    }

    @Test
    fun `quotes working directory for shell`() {
        assertEquals(
            "cd '/opt/it'\"'\"'s apps' && sh start.sh",
            buildRemoteCommand("start.sh", "/opt/it's apps")
        )
    }
}
