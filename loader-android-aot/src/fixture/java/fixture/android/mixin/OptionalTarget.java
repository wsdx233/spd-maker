package fixture.android.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "fixture.optional.NotInThisKernel", remap = false)
public abstract class OptionalTarget { }
