package matsukari.kizuna.asm;

import org.apache.logging.log4j.LogManager;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import net.minecraft.launchwrapper.IClassTransformer;

/**
 * Lets emotes have the last word on the pose of a player (and of the armor, which is posed by the same method),
 * and makes the Forge login wait for the packet that ends the vanilla one.
 */
public class Transformer implements IClassTransformer {
    private static final String HOOKS = "matsukari/kizuna/client/EmotePlayer";

    @Override
    public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null) return null;
        if (transformedName.equals("net.minecraft.client.model.ModelBiped")) return patchModel(bytes);
        if (transformedName.equals("net.minecraftforge.fml.common.network.internal.FMLNetworkHandler")) return patchLogin(bytes);
        return bytes;
    }

    private static byte[] patchLogin(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        for (MethodNode m : node.methods) {
            if (!m.name.equals("fmlServerHandshake")) continue;
            InsnList start = new InsnList();
            start.add(new VarInsnNode(Opcodes.ALOAD, 1));
            start.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "matsukari/kizuna/LoginFix", "settle", "(Lnet/minecraft/network/NetworkManager;)V", false));
            m.instructions.insert(start);
        }
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(w);
        return w.toByteArray();
    }

    private static byte[] patchModel(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        boolean patched = false;
        for (MethodNode m : node.methods) {
            if (!m.name.equals("func_78087_a") && !m.name.equals("setRotationAngles")) continue;
            // at the end the frame of the method no longer knows its arguments, so the entity is handed over at the start
            InsnList start = new InsnList();
            start.add(new VarInsnNode(Opcodes.ALOAD, 7));
            start.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOKS, "begin", "(Lnet/minecraft/entity/Entity;)V", false));
            m.instructions.insert(start);
            for (AbstractInsnNode insn : m.instructions.toArray()) {
                if (insn.getOpcode() != Opcodes.RETURN) continue;
                InsnList call = new InsnList();
                call.add(new VarInsnNode(Opcodes.ALOAD, 0));
                call.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOKS, "pose", "(Lnet/minecraft/client/model/ModelBiped;)V", false));
                m.instructions.insertBefore(insn, call);
                patched = true;
            }
        }
        if (!patched) {
            LogManager.getLogger("Kizuna").error("The player model could not be patched, emotes will not be visible");
            return bytes;
        }
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(w);
        return w.toByteArray();
    }
}
