package jp.taro.spelllimit;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Urushi copied every dropped item twice a tick, only to ask the copy for its world and its block. The item itself gives
 * the same answers, so the copying is taken out: "this.copy()" becomes "this". If Urushi is gone or different, nothing
 * happens.
 */
public final class ItemPatch implements IMixinConfigPlugin {
    @Override
    public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {
        if (!mixin.endsWith(".UrushiItemMixin")) {
            return;
        }
        for (MethodNode method : node.methods) {
            if (!method.name.endsWith("$tickInject") || !fromUrushi(method)) {
                continue;
            }
            for (AbstractInsnNode step : method.instructions.toArray()) {
                if (step instanceof MethodInsnNode call && call.name.equals("m_32066_")
                        && call.desc.equals("()Lnet/minecraft/world/entity/item/ItemEntity;")) {
                    method.instructions.remove(step);
                }
            }
        }
    }

    private static boolean fromUrushi(MethodNode method) {
        if (method.visibleAnnotations != null) {
            for (AnnotationNode note : method.visibleAnnotations) {
                if (note.desc.endsWith("/MixinMerged;") && note.values != null
                        && note.values.contains("com.iwaliner.urushi.mixin.ItemEntityMixin")) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        return true;
    }

    @Override
    public void acceptTargets(Set<String> mine, Set<String> others) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {
    }
}
