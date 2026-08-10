package ink.szd.pz_optimize_framework.bootstrap;

import org.spongepowered.asm.service.IMixinServiceBootstrap;

public class PZMixinServiceBootstrap implements IMixinServiceBootstrap {

    @Override
    public String getName() {
        return "ProjectZomboidGameService";
    }

    @Override
    public void bootstrap() {
        System.out.println("PZMixinServiceBootstrap called!!");
    }

    @Override
    public String getServiceClassName() {
        return "ink.szd.pz_optimize_framework.bootstrap.PZMixinServiceBootstrap";
    }
}