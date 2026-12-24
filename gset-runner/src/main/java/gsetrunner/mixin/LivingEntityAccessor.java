package gsetrunner.mixin;

import java.util.List;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The swirls around a mob are all the server tells about its effects. */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {
	@Accessor("DATA_EFFECT_PARTICLES")
	static EntityDataAccessor<List<ParticleOptions>> gsetrunner$swirls() {
		throw new AssertionError();
	}
}
