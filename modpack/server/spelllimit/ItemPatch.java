package jp.taro.spelllimit;

import java.util.List;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Urushi copied every dropped item twice a tick, only to ask the copy for its world and its block. The item itself gives
 * the same answers, so the copying is taken out: "this.copy()" becomes "this". If Urushi is gone or different, nothing
 * happens.
 *
 * Superb Warfare goes through every entity of the world for each projectile; it is given only the vehicles instead.
 * See {@link Vehicles}.
 *
 * Mekanism Extras' radiance alloy makes ultimate logistical transporters absolute ones, but asked the wrong question of
 * the new one ("are you one of Mekanism's own upgradeable pipes?") before handing over what the old one held. So its
 * color, its connection settings and the items inside it were lost. Now it asks for its own kind.
 */
public final class ItemPatch implements IMixinConfigPlugin {
    @Override
    public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {
        if (mixin.endsWith(".LevelMixin")) {
            onlyVehicles(node);
            return;
        }
        if (mixin.endsWith(".TransporterUpgradeMixin")) {
            keepTransporterContents(node);
            return;
        }
        if (!mixin.endsWith(".UrushiItemMixin")) {
            return;
        }
        for (MethodNode method : node.methods) {
            if (!method.name.endsWith("$tickInject") || !from(method, "com.iwaliner.urushi.mixin.ItemEntityMixin")) {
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

    private static void keepTransporterContents(ClassNode node) {
        String own = "com/jerry/mekanism_extras/common/content/network/transmitter/IExtraUpgradeableTransmitter";
        for (MethodNode method : node.methods) {
            if (!method.name.equals("onExtraAlloyInteraction")) {
                continue;
            }
            TypeInsnNode asked = null;
            for (AbstractInsnNode step : method.instructions.toArray()) {
                if (!(step instanceof TypeInsnNode type)) {
                    continue;
                }
                if (type.getOpcode() == Opcodes.INSTANCEOF) {
                    asked = type;
                } else if (type.getOpcode() == Opcodes.CHECKCAST && type.desc.equals(own) && asked != null
                        && asked.desc.equals("mekanism/common/content/network/transmitter/IUpgradeableTransmitter")) {
                    asked.desc = own;
                    LogManager.getLogger("spelllimit").info("Upgraded logistical transporters keep their contents");
                }
            }
        }
    }

    private static void onlyVehicles(ClassNode node) {
        for (MethodNode method : node.methods) {
            if (!method.name.endsWith("$getEntities") || (method.access & Opcodes.ACC_STATIC) != 0
                    || !from(method, "com.atsuishio.superbwarfare.mixins.LevelMixin")) {
                continue;
            }
            for (AbstractInsnNode step : method.instructions.toArray()) {
                if (step instanceof MethodInsnNode call && call.name.equals("m_142273_")
                        && call.desc.equals("()Ljava/lang/Iterable;")) {
                    InsnList instead = new InsnList();
                    instead.add(new InsnNode(Opcodes.POP));
                    instead.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    instead.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "jp/taro/spelllimit/Vehicles", "in",
                            "(Lnet/minecraft/world/level/Level;)Ljava/lang/Iterable;", false));
                    method.instructions.insertBefore(step, instead);
                    method.instructions.remove(step);
                    LogManager.getLogger("spelllimit").info("Projectiles only look through the vehicles");
                }
            }
        }
    }

    private static boolean from(MethodNode method, String mixin) {
        if (method.visibleAnnotations != null) {
            for (AnnotationNode note : method.visibleAnnotations) {
                if (note.desc.endsWith("/MixinMerged;") && note.values != null
                        && note.values.contains(mixin)) {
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
