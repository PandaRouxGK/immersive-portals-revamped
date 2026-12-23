package qouteall.imm_ptl.core.ducks;

import net.minecraft.client.particle.Particle;

import java.util.Queue;

public interface IEParticleGroup {
    Queue<Particle> ip_getParticles();
}
