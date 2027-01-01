package io.eneros.edge.modes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.openems.edge.common.test.DummyComponentManager;
import io.openems.edge.ess.api.MetaEss;
import io.openems.edge.ess.test.DummyManagedSymmetricEss;

class BatteryPowerTest {

	private static final class Cluster extends DummyManagedSymmetricEss implements MetaEss {
		private String[] parts = { "ess0", "ess1" };

		private Cluster() {
			super("cluster0");
		}

		@Override
		public String[] getEssIds() {
			return this.parts;
		}

		@Override
		public boolean addToSum() {
			return false;
		}
	}

	private final DummyManagedSymmetricEss ess0 = new DummyManagedSymmetricEss("ess0");
	private final DummyManagedSymmetricEss ess1 = new DummyManagedSymmetricEss("ess1");
	private final Cluster cluster = new Cluster();
	private final DummyComponentManager components = new DummyComponentManager();
	private final BatteryPower sut = new BatteryPower();

	@BeforeEach
	void before() {
		this.components.addComponent(this.ess0).addComponent(this.ess1).addComponent(this.cluster);
	}

	private static void arrive(DummyManagedSymmetricEss battery, int watt) {
		battery.getActivePowerChannel().setNextValue(watt);
		battery.getActivePowerChannel().nextProcessImage();
	}

	@Test
	void aSingleBatteryIsWatchedItself() throws Exception {
		assertFalse(this.sut.hasArrived());
		this.sut.watch(this.ess0, this.components);
		assertFalse(this.sut.hasArrived());
		arrive(this.ess0, 700);
		assertTrue(this.sut.hasArrived());
		assertEquals(700, this.sut.get());
		this.sut.reset();
		assertFalse(this.sut.hasArrived());
	}

	/** The cluster itself sends no value here, as in OpenEMS while the power stays the same. */
	@Test
	void aClusterAtRestHasNewValues() throws Exception {
		this.sut.watch(this.cluster, this.components);
		for (var i = 0; i < 3; i++) {
			arrive(this.ess0, 0);
			assertFalse(this.sut.hasArrived()); // the values must be of the same moment
			arrive(this.ess1, 0);
			assertTrue(this.sut.hasArrived());
			assertEquals(0, this.sut.get());
			this.sut.reset();
		}
		arrive(this.ess0, 1500);
		arrive(this.ess1, -200);
		assertEquals(1300, this.sut.get());
	}

	@Test
	void aMissingBatteryDoesNotStopTheOthers() throws Exception {
		this.cluster.parts = new String[] { "ess0", "ess9" };
		this.sut.watch(this.cluster, this.components);
		arrive(this.ess0, 800);
		assertTrue(this.sut.hasArrived());
		assertEquals(800, this.sut.get());
	}

	@Test
	void theBatteriesOfAClusterCanChange() throws Exception {
		this.sut.watch(this.cluster, this.components);
		arrive(this.ess1, 300);
		this.cluster.parts = new String[] { "ess1" };
		this.sut.watch(this.cluster, this.components);
		assertFalse(this.sut.hasArrived());
		arrive(this.ess1, 400);
		assertTrue(this.sut.hasArrived());
		assertEquals(400, this.sut.get());
		this.sut.close();
		assertFalse(this.sut.hasArrived());
	}
}
