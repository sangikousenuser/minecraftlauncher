package jp.taro.spelllimit.mixin;

import com.illusivesoulworks.polymorph.api.common.capability.IBlockEntityRecipeData;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Optional;
import jp.taro.spelllimit.OwnGrid;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** Polymorph keeps one choice of recipe per block; a player with an own grid chooses for that one. */
@Pseudo
@Mixin(targets = "com.illusivesoulworks.polymorph.common.impl.PolymorphCommon", remap = false)
abstract class PolymorphMixin {
    @WrapMethod(method = "getRecipeDataFromBlockEntity", remap = false)
    private Optional<? extends IBlockEntityRecipeData> spelllimit$ownGrid(AbstractContainerMenu menu,
            Operation<Optional<? extends IBlockEntityRecipeData>> original) {
        if (menu instanceof OwnGrid.Menu terminal && terminal.spelllimit$grid() != null
                && terminal.spelllimit$grid().choices instanceof IBlockEntityRecipeData choices) {
            return Optional.of(choices);
        }
        return original.call(menu);
    }
}
