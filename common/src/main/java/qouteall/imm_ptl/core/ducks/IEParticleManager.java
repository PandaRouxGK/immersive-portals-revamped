package qouteall.imm_ptl.core.ducks;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.ParticleRenderType;

import java.util.Map;

public interface IEParticleManager {
    void ip_setWorld(ClientLevel world);

    /** Immersive Aeronautics: particle groups by render type, for moving far-half particles (IPStraddleParticles). */
    Map<ParticleRenderType, ParticleGroup<?>> ip_getParticleGroups();
}
