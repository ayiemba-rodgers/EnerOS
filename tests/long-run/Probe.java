package io.eneros.test;

import java.io.*;
import java.nio.file.*;

import org.osgi.service.component.annotations.*;
import org.osgi.service.event.*;

import io.openems.common.types.ChannelAddress;
import io.openems.edge.common.component.ComponentManager;
import io.openems.edge.common.event.EdgeEventConstants;

/** Test only. Writes one line for each control cycle, with the Channels of the file probe.channels. */
@Component(immediate = true, service = EventHandler.class, property = "event.topics=" + EdgeEventConstants.TOPIC_CYCLE_AFTER_WRITE)
public class Probe implements EventHandler {
	private final String[] channels;
	private final Writer out;
	@Reference ComponentManager cm;

	@Activate
	public Probe() throws IOException {
		this.channels = Files.readString(Path.of(System.getProperty("probe.channels"))).trim().split("\\s+");
		this.out = new BufferedWriter(new FileWriter(System.getProperty("probe.file"), true));
	}

	@Override
	public void handleEvent(Event e) {
		final var rt = Runtime.getRuntime();
		var b = new StringBuilder("{\"m\":" + System.nanoTime() / 1000000 + ",\"t\":" + System.currentTimeMillis() + ",\"heap\":" + (rt.totalMemory() - rt.freeMemory()) / 1048576);
		for (var c : this.channels) {
			Object v;
			try { v = this.cm.getChannel(ChannelAddress.fromString(c)).getNextValue().get(); } catch (Exception x) { v = null; }
			b.append(",\"").append(c).append("\":").append(v == null ? "null" : v instanceof Number || v instanceof Boolean ? v : "\"" + v.toString().replace("\"", "'") + "\"");
		}
		try { this.out.write(b + "}\n"); this.out.flush(); } catch (IOException x) { throw new RuntimeException(x); }
	}
}
