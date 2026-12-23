package qouteall.imm_ptl.core.mixin.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Particle.class)
public interface IEParticle {
    @Accessor("level")
    ClientLevel portal_getWorld();

    // Immersive Aeronautics: moving a particle into another world (far half of a straddling ship, IPStraddleParticles)
    @org.spongepowered.asm.mixin.Mutable
    @Accessor("level")
    void ip_setWorld(ClientLevel world);

    @Accessor("xo")
    double ip_getXo();

    @Accessor("yo")
    double ip_getYo();

    @Accessor("zo")
    double ip_getZo();

    @org.spongepowered.asm.mixin.Mutable
    @Accessor("xo")
    void ip_setXo(double value);

    @org.spongepowered.asm.mixin.Mutable
    @Accessor("yo")
    void ip_setYo(double value);

    @org.spongepowered.asm.mixin.Mutable
    @Accessor("zo")
    void ip_setZo(double value);

    @Accessor("xd")
    double ip_getXd();

    @Accessor("yd")
    double ip_getYd();

    @Accessor("zd")
    double ip_getZd();

    @org.spongepowered.asm.mixin.Mutable
    @Accessor("xd")
    void ip_setXd(double value);

    @org.spongepowered.asm.mixin.Mutable
    @Accessor("yd")
    void ip_setYd(double value);

    @org.spongepowered.asm.mixin.Mutable
    @Accessor("zd")
    void ip_setZd(double value);
}
