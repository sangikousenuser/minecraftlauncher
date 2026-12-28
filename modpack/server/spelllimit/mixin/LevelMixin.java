package jp.taro.spelllimit.mixin;

import com.google.common.collect.ImmutableList;
import java.util.List;
import java.util.function.Predicate;
import jp.taro.spelllimit.Solid;
import jp.taro.spelllimit.Vehicles;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** Level.getEntityCollisions, which Level itself only inherits: the same steps, with dropped items left out. See {@link Solid}. And the list of {@link Vehicles}. */
@Mixin(value = Level.class, remap = false)
abstract class LevelMixin implements LevelAccessor, Vehicles.Holder {
    @Unique
    private volatile Vehicles.Known spelllimit$known;

    @Shadow
    protected abstract LevelEntityGetter<Entity> m_142646_();

    @Override
    public Vehicles.Known spelllimit$vehicles() {
        return spelllimit$known;
    }

    @Override
    public void spelllimit$vehicles(Vehicles.Known known) {
        spelllimit$known = known;
    }

    @Override
    public Iterable<Entity> spelllimit$everything() {
        return m_142646_().m_142273_();
    }

    @Override
    public List<VoxelShape> m_183134_(Entity asker, AABB box) {
        if (box.m_82309_() < 1.0E-7) {
            return List.of();
        }
        Predicate<Entity> solid = asker == null ? EntitySelector.f_185987_ : EntitySelector.f_20408_.and(asker::m_7337_);
        boolean usual = Solid.usual(asker);
        Thread before = usual ? Solid.begin() : null;
        List<Entity> found;
        try {
            found = ((Level) (Object) this).m_6249_(asker, box.m_82400_(1.0E-7), solid);
        } finally {
            if (usual) {
                Solid.end(before);
            }
        }
        if (found.isEmpty()) {
            return List.of();
        }
        ImmutableList.Builder<VoxelShape> shapes = ImmutableList.builderWithExpectedSize(found.size());
        for (Entity entity : found) {
            shapes.add(Shapes.m_83064_(entity.m_20191_()));
        }
        return shapes.build();
    }
}
