package com.stormlab.tornado.mobile;

import com.stormlab.tornado.DebrisSystem;
import com.stormlab.tornado.DebrisSystem.DebrisBlock;
import com.stormlab.tornado.DebrisSystem.UprootedTree;
import com.stormlab.tornado.Tornado;
import com.stormlab.tornado.TornadoData;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Called on the logical server only. Preserve the base mod's packet format and 64-piece cap. */
public final class MobileLift {
    private MobileLift() {}
    private static final class Air {
        final List<DebrisBlock> blocks = new ArrayList<>();
        final List<UprootedTree> trees = new ArrayList<>();
        final WeakHashMap<DebrisBlock,Tornado> owners = new WeakHashMap<>();
    }
    private static final WeakHashMap<TornadoData, Air> worlds = new WeakHashMap<>();
    private static Air current = new Air();

    // The original mod uses two shared server lists for all dimensions. Swap their
    // contents before tick or console action, never ticking Overworld debris in the End.
    public static TornadoData context(ServerLevel level) {
        TornadoData data = TornadoData.get(level);
        Air next = worlds.computeIfAbsent(data, k -> new Air());
        if (next != current) {
            swap(DebrisSystem.SERVER_BLOCKS, current.blocks, next.blocks);
            swap(DebrisSystem.SERVER_TREES, current.trees, next.trees);
            current = next;
        }
        return data;
    }
    private static <T> void swap(List<T> active, List<T> previous, List<T> next) {
        if (!active.isEmpty()) { previous.addAll(active); active.clear(); }
        if (!next.isEmpty()) { active.addAll(next); next.clear(); }
    }

    // Both console CREATE and CREATE_HISTORICAL use this path. Keep the user's
    // direction, strength, damage setting and radius. Never force-load terrain.
    public static boolean place(List<Tornado> list, Tornado t, ServerPlayer player, Tornado draft) {
        if (t.isHistorical()) {
            ServerLevel level = player.serverLevel();
            if (draft != t) {
                t.destroy = draft.destroy;
                t.direction = (player.getYRot() % 360 + 360) % 360;
            }
            double dx = t.x - player.getX(), dz = t.z - player.getZ();
            double distance = Math.hypot(dx, dz);
            double range = Math.min(level.getServer().getPlayerList().getSimulationDistance(),
                                    level.getServer().getPlayerList().getViewDistance()) * 16.0;
            // At two chunks the near edge, not the centre of a 400-block wedge,
            // must reach the loaded area. Keep the player outside the main core.
            double near = Math.min(26, Math.max(12, range * 0.42));
            double target = Math.min(distance, Math.min(t.damageRadius + near,
                    Math.max(t.effectiveRadius(0, 0) + near, range * 0.75)));
            if (distance > target && target > 0) {
                t.x = player.getX() + dx * target / distance;
                t.z = player.getZ() + dz * target / distance;
                int x = Mth.floor(t.x), z = Mth.floor(t.z);
                if (level.hasChunk(x >> 4,z >> 4))
                    t.y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x,z);
            }
        }
        return list.add(t);
    }

    public static boolean historical(ServerLevel level, Tornado t) { return t.isHistorical(); }

    /** True means the historical pass replaces vanilla mod damage, including when full. */
    public static boolean lift(ServerLevel level, Tornado t) {
        if (!t.isHistorical()) return false;
        if (!t.destroy || t.budget < 1 || t.touchdown() < .94f || t.strength() <= .25f
                || !DebrisSystem.canSpawnBlock()) return true;
        RandomSource rng = level.getRandom();
        double radius = Math.min(220, t.damageRadius);
        if (!(radius > 0)) return true;
        ServerPlayer observer = null;
        double best = Double.POSITIVE_INFINITY;
        for (ServerPlayer p : level.players()) {
            double dx = p.getX()-t.x, dz = p.getZ()-t.z;
            double d = dx*dx+dz*dz;
            if (d < best && !p.isSpectator()) { best = d; observer = p; }
        }
        int quota = Math.min(t.budget, t.presetId == 2 || t.presetId == 4 ? 4 : 3);
        int checks = Math.min(36, t.budget);
        int subs = t.effectiveSubCount();
        double[] sub = subs == 0 ? null : t.effectiveSub((t.age / 3) % subs, t.age);
        boolean local = observer != null && best < (radius+32)*(radius+32);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int ground = 0;
        for (int i=0; i<checks && quota>0 && DebrisSystem.canSpawnBlock(); i++) {
            double cx=t.x, cz=t.z, reach=radius;
            if (local && (i % 3 != 2)) {
                // Bias towards the visible sector, but never pull past the wind radius.
                double f = Math.min(1, 15 / Math.max(1, Math.sqrt(best)));
                cx = observer.getX() + (t.x-observer.getX())*f;
                cz = observer.getZ() + (t.z-observer.getZ())*f;
                reach = Math.min(radius, i%3 == 0 ? 14 : 29);
            } else if (sub != null && (i&1)==0) {
                cx += sub[0]; cz += sub[1]; reach = Math.max(5, t.effectiveSubRadius(0)*1.35);
            }
            double theta = rng.nextDouble()*Math.PI*2, r = Math.sqrt(rng.nextDouble())*reach;
            int x = Mth.floor(cx+Math.cos(theta)*r), z = Mth.floor(cz+Math.sin(theta)*r);
            double dx=x+.5-t.x, dz=z+.5-t.z;
            if (dx*dx+dz*dz > radius*radius || !level.hasChunk(x >> 4,z >> 4)) continue;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE,x,z)-1;
            if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) continue;
            pos.set(x,y,z);
            if (!level.getWorldBorder().isWithinBounds(pos)) continue;
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                    || state.getRenderShape()!=RenderShape.MODEL || state.is(BlockTags.WITHER_IMMUNE)
                    || state.is(Blocks.BEDROCK) || state.is(Blocks.OBSIDIAN)) continue;
            float hardness = state.getDestroySpeed(level,pos);
            if (!(hardness >= 0 && hardness <= (t.presetId==1 ? 3.5f : 5f))
                    || state.getBlock().getExplosionResistance() >= 600) continue;
            boolean soil = DebrisSystem.isRootSoil(state) || state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK);
            if (soil && ground >= 2) continue;
            BlockPos at = pos.immutable();
            if (state.is(BlockTags.LOGS) && t.treeChance > rng.nextFloat() && DebrisSystem.canSpawnTree()
                    && level.hasChunksAt(x-5, y-1, z-5, x+5, y+17, z+5)
                    && DebrisSystem.tryUprootTree(level,at,t)) { --quota; continue; }
            if (!level.setBlock(at, Blocks.AIR.defaultBlockState(), 3)) continue;
            DebrisSystem.spawnBlock(level,at,state,t,0,.5,0);
            List<DebrisBlock> pieces = DebrisSystem.SERVER_BLOCKS;
            DebrisBlock b = pieces.get(pieces.size()-1);
            current.owners.put(b,t);
            b.heightVel = (float)((.60 + .23*t.lift + rng.nextDouble()*.55)/Math.max(40,t.height));
            b.orbitSpeed = .025f + rng.nextFloat()*.014f;
            b.maxAge = 64 + rng.nextInt(32);
            if (soil) ++ground;
            --quota;
        }
        return true;
    }

    public static void step(ServerLevel level, TornadoData data) {
        DebrisSystem.serverTick(level,data);
        if (current.owners.isEmpty()) return;
        for (DebrisBlock b : DebrisSystem.SERVER_BLOCKS) {
            Tornado t = current.owners.get(b);
            if (t == null || b.falling || !data.list.contains(t)) continue;
            // Use the previous real position. The stock orbit snaps near-centre
            // pickups out to the rim and moves an El Reno shard tens of blocks per tick.
            double x=b.px-t.x, z=b.pz-t.z;
            double radius = Math.max(.1,Math.hypot(x,z));
            double core = Math.min(16,Math.max(3,t.effectiveRadius(0,t.age)*.16));
            double speed = Math.min(2.8,.48+.38*t.pull+Math.min(1,b.age*.055));
            b.radius = radius + Mth.clamp((core-radius)*.085, -speed, .38);
            b.angle = Math.atan2(z,x) + t.spinDir*Math.min(.16,(.85+.48*t.pull)/Math.max(2,b.radius));
            b.x = t.x + Math.cos(b.angle)*b.radius;
            b.z = t.z + Math.sin(b.angle)*b.radius;
            b.y = b.py + b.heightVel*t.height*(.52+.48*Math.min(1,b.age/13.0));
            b.heightFrac = Mth.clamp((b.y-t.y)/Math.max(40,t.height),.005,.95);
        }
    }
}
