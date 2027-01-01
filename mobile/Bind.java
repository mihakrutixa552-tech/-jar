// Build-only hooks. The resulting mod does not load ASM or a transformer at runtime.
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import jdk.internal.org.objectweb.asm.*;
import jdk.internal.org.objectweb.asm.tree.*;

public class Bind implements Opcodes {
    static final String P="com/stormlab/tornado/", WIND=P+"mobile/MobileLift", PHONE=P+"mobile/MobileRender";
    static final String LEVEL="Lnet/minecraft/server/level/ServerLevel;", T="L"+P+"Tornado;";
    static final String PAIR="("+LEVEL+T+")Z";
    static MethodInsnNode call(String owner,String name,String desc){return new MethodInsnNode(INVOKESTATIC,owner,name,desc,false);}
    static void check(boolean ok,String site){if(!ok)throw new AssertionError("Unexpected base at "+site);}
    static void gate(MethodNode m,String handler){
        check(m.desc.equals("("+LEVEL+T+")V") && (m.access&ACC_STATIC)!=0,m.name);
        InsnList h=new InsnList(); LabelNode keep=new LabelNode();
        h.add(new VarInsnNode(ALOAD,0)); h.add(new VarInsnNode(ALOAD,1));
        h.add(call(WIND,handler,PAIR)); h.add(new JumpInsnNode(IFEQ,keep));
        h.add(new InsnNode(RETURN)); h.add(keep); h.add(new FrameNode(F_SAME,0,null,0,null));
        m.instructions.insert(h);
    }
    static void edit(String file, ClassNode c){
        int contexts=0, places=0, steps=0, checks=0, alpha=0, depth=0, quality=0, regs=0, gates=0;
        for (MethodNode m:c.methods) {
            boolean server=file.equals("ServerLogic"), renderer=file.equals("client/TornadoRenderer");
            if(server && m.name.equals("damage")) {gate(m,"lift"); gates++;}
            if(server && m.name.equals("scour")) {gate(m,"historical"); gates++;}
            for (AbstractInsnNode ins:m.instructions.toArray()) {
                if (ins instanceof MethodInsnNode k) {
                    if(server && (m.name.equals("tick")||m.name.equals("action")) && k.owner.equals(P+"TornadoData") && k.name.equals("get")) {
                        k.owner=WIND; k.name="context"; contexts++;
                    }
                    if(server && m.name.equals("action") && k.owner.equals("java/util/List") && k.name.equals("add")) {
                        check(m.desc.equals("(Lnet/minecraft/server/level/ServerPlayer;I"+T+")V"),"spawn");
                        m.instructions.insertBefore(k,new VarInsnNode(ALOAD,0));
                        m.instructions.insertBefore(k,new VarInsnNode(ALOAD,2));
                        m.instructions.set(k,call(WIND,"place","(Ljava/util/List;"+T+"Lnet/minecraft/server/level/ServerPlayer;"+T+")Z")); places++;
                    }
                    if(server && m.name.equals("tick") && k.owner.equals(P+"DebrisSystem") && k.name.equals("serverTick")) {
                        k.owner=WIND; k.name="step"; steps++;
                    }
                    if(renderer && m.name.equals("render") && k.owner.equals(P+"client/VolumeRenderer") && k.name.equals("ready")) {
                        k.owner=PHONE; k.name="volumeReady"; checks++;
                    }
                    if(renderer && m.name.equals("render") && k.owner.equals("net/minecraft/util/Mth") && k.desc.equals("(III)I")) {
                        m.instructions.insert(k,call(PHONE,"detail","(I)I")); quality++;
                    }
                }
                if(file.equals("client/ClientSetup") && ins instanceof InvokeDynamicInsnNode dyn) {
                    for(int i=0;i<dyn.bsmArgs.length;i++) {
                        if(dyn.bsmArgs[i] instanceof Handle h && h.getOwner().equals(P+"client/VolumeRenderer") && h.getName().equals("register")) {
                            dyn.bsmArgs[i]=new Handle(H_INVOKESTATIC,PHONE,"register",h.getDesc(),false); regs++;
                        }
                    }
                }
                if(file.equals("client/InsideFX") && ins instanceof LdcInsnNode constant) {
                    if(m.name.equals("drawOverlay") && constant.cst.equals(255f)){constant.cst=46f;alpha++;}
                    if(m.name.equals("renderFog") && constant.cst.equals(.8f)){constant.cst=13f;depth++;}
                }
            }
        }
        switch(file){
            case "ServerLogic" -> check(contexts==2 && places==2 && steps==1 && gates==2,"server hooks");
            case "client/TornadoRenderer" -> check(checks==1 && quality==1,"renderer");
            case "client/ClientSetup" -> check(regs==1,"shader register");
            case "client/InsideFX" -> check(alpha==1 && depth==1,"inside fog");
            default -> throw new AssertionError(file);
        }
    }
    public static void main(String[] args) throws Exception {
        try(ZipFile src=new ZipFile(args[0])) {
            for(String file:List.of("ServerLogic","client/TornadoRenderer","client/ClientSetup","client/InsideFX")) {
                String entry=P+file+".class";
                ClassNode c=new ClassNode();
                new ClassReader(src.getInputStream(src.getEntry(entry))).accept(c,0);
                edit(file,c);
                ClassWriter cw=new ClassWriter(ClassWriter.COMPUTE_MAXS);
                c.accept(cw);
                Path target=Path.of("bindings",entry);
                Files.createDirectories(target.getParent());
                Files.write(target,cw.toByteArray());
                System.out.println("Verified hooks in "+file);
            }
        }
    }
}
