package kittracker.plan;

/** Something a kit can hold: a plain item by key, or a piece of gear whose enchantments matter. */
public sealed interface Thing permits Thing.Plain, Gear {
	record Plain(String key) implements Thing {}
}
