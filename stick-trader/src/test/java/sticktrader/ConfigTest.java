package sticktrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ConfigTest {
	@Test
	void hostLeavesOutThePort() {
		assertEquals("play.example.net", Config.host(" Play.Example.net:25566 "));
		assertEquals("play.example.net", Config.host("play.example.net"));
		assertEquals("[::1]", Config.host("[::1]:25565"));
		assertEquals("::1", Config.host("::1"));
	}

	@Test
	void startsOffOnStrictServers() {
		Config config = new Config();
		assertFalse(config.isOn("donutsmp.net"));
		assertFalse(config.isOn("eu.donutsmp.net"));
		assertTrue(config.isOn("notdonutsmp.net"));
		config.servers.put("donutsmp.net", true);
		assertTrue(config.isOn("donutsmp.net"));
		config.servers.put("play.example.net", false);
		assertFalse(config.isOn("play.example.net"));
	}
}
