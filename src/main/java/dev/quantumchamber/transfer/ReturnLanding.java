package dev.quantumchamber.transfer;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.BrushableBlock;
import net.minecraft.block.FallingBlock;
import net.minecraft.block.FluidBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/**
 * 1.3.3 S12（使用者 2026-12-22「清出安全的落點」）：把玩家與走廊掉落物放進艙內之前挑安全的位置，原艙與投影艙共用。
 * <ol>
 * <li>先照 {@link ChamberReturnPlacement} 的順序找安全的位置（{@link #safe}）；安全的位置比人少時共用，不把人放到不安全的位置。</li>
 * <li>整座艙都沒有安全的位置時清一次（{@link #clear}）：移除艙內 5×5×5 的岩漿與火；還是沒有，就挖開一個落點，挖掉的方塊照原版掉落。艙體自己的方塊不動。</li>
 * </ol>
 * 清理以「這趟旅程的這個人」為單位，各最多一次（走廊掉落物合起來算一個）：移動一直沒成功時不會每個 tick 重複挖，晚回來的隊友遇到艙內又被填滿時仍有安全的落點。
 * <p>艙門從門口擋得住岩漿：門格在任何開關狀態都不能被流體填入（{@code QuantumBulkheadBlock.canFillWithFluid}）。只有外殼缺格時艙外的岩漿會流進來；清掉之後最快也要
 * 一次流體 tick（主世界 30、地獄 10 ticks）才碰得到人，而返還在清理的同一個 tick 完成，之後玩家可以自己走開。
 */
public final class ReturnLanding {
    /** 挑到的位置（腳底中心）；{@code safe} 為 false 時是沿用的預設位置（清過之後仍沒有安全的位置）。 */
    public record Landing(Vec3d position,boolean safe) {}

    private final Map<UUID,Set<UUID>> cleared=new HashMap<>();

    /** 玩家的返還落點。{@code sources} 是這趟全部參與者的來源位置（決定順序）。 */
    public Landing player(UUID session,ServerWorld world,ChamberFrame frame,Map<UUID,Vec3d> sources,UUID player) {
        var size=EntityType.PLAYER.getDimensions();
        var found=choosePlayer(world,frame,sources,player,size);
        if(found.safe() || !clearOnce(session,player,world,frame,size)) return found;
        return choosePlayer(world,frame,sources,player,size);
    }

    /** 入場失敗的回復：入場前站的位置安全就照原位，否則和返還一樣挑。 */
    public Vec3d rollback(UUID session,ServerWorld world,ChamberFrame frame,Map<UUID,Vec3d> sources,UUID player) {
        var origin=sources.get(player);
        if(safe(world,frame,origin,EntityType.PLAYER.getDimensions())) return origin;
        var found=player(session,world,frame,sources,player);
        return found.safe() ? found.position() : origin;
    }

    /** 走廊掉落物、投射物與經驗球：正中央安全就照舊放正中央。 */
    public Vec3d entity(UUID session,ServerWorld world,ChamberFrame frame,Entity entity) {
        var size=entity.getDimensions(entity.getPose());
        var found=chooseEntity(world,frame,size);
        if(!found.safe() && clearOnce(session,session,world,frame,size)) found=chooseEntity(world,frame,size);
        return found.position();
    }

    /** 只留還在的旅程。 */
    public void retain(Set<UUID> sessions) { cleared.keySet().retainAll(sessions); }

    private static Landing choosePlayer(ServerWorld world,ChamberFrame frame,Map<UUID,Vec3d> sources,UUID player,EntityDimensions size) {
        var known=new HashMap<Vec3d,Boolean>();
        Predicate<Vec3d> safe=position -> known.computeIfAbsent(position,at -> safe(world,frame,at,size));
        var plan=ChamberReturnPlacement.plan(frame,List.copyOf(sources.keySet()),sources,safe);
        var position=plan.get(player);
        if(safe.test(position)) return new Landing(position,true);
        // 安全的位置都被排在前面的人取走：共用，依順序輪流。
        var shared=ChamberReturnPlacement.candidates(frame).stream().filter(safe).toList();
        return shared.isEmpty() ? new Landing(position,false) : new Landing(shared.get(List.copyOf(plan.keySet()).indexOf(player)%shared.size()),true);
    }

    private static Landing chooseEntity(ServerWorld world,ChamberFrame frame,EntityDimensions size) {
        var center=ChamberSpaceCoordinates.position(frame,3.5,1,3.5);
        if(safe(world,frame,center,size)) return new Landing(center,true);
        return ChamberReturnPlacement.candidates(frame).stream().filter(position -> safe(world,frame,position,size)).findFirst()
                .map(position -> new Landing(position,true)).orElse(new Landing(center,false));
    }

    /**
     * 會傷人的方塊，清單只在這裡：原版判斷生怪位置用的同一份（火、靈魂火、岩漿、岩漿塊、點燃的營火、裝岩漿的鍋釜、凋零玫瑰、甜莓叢、仙人掌、細雪），另加任何含岩漿的格。
     * 水不算。
     */
    private static boolean hurts(BlockState state) {
        return EntityType.PLAYER.isInvalidSpawn(state) || state.getFluidState().isIn(FluidTags.LAVA);
    }

    /**
     * 腳底中心在 {@code feet} 是否安全：bbox 不與方塊或實心實體碰撞、碰到的格都不傷人；往下到撐得住他的方塊為止（含）也都不傷人，而且在艙體地板之前撐得住；
     * 頭上沒有懸空、會掉下來埋住他的方塊。
     */
    static boolean safe(ServerWorld world,ChamberFrame frame,Vec3d feet,EntityDimensions size) {
        var box=size.getBoxAt(feet);
        if(!world.isSpaceEmpty(box)) return false;
        var min=BlockPos.ofFloored(box.minX,box.minY,box.minZ); var max=BlockPos.ofFloored(box.maxX-1e-7,box.maxY-1e-7,box.maxZ-1e-7);
        for(var pos : BlockPos.iterate(min,max)) if(hurts(world.getBlockState(pos))) return false;
        int ceiling=frame.controllerPos().getY();
        for(int x=min.getX();x<=max.getX();x++) for(int z=min.getZ();z<=max.getZ();z++) {
            var above=new BlockPos.Mutable(x,max.getY()+1,z);
            while(above.getY()<ceiling && FallingBlock.canFallThrough(world.getBlockState(above))) above.move(0,1,0);
            if(above.getY()<ceiling && falls(world.getBlockState(above))) return false;
        }
        for(int y=(int)Math.floor(box.minY-1e-7);y>=ceiling-6;y--) {
            for(int x=min.getX();x<=max.getX();x++) for(int z=min.getZ();z<=max.getZ();z++)
                if(hurts(world.getBlockState(new BlockPos(x,y,z)))) return false;
            if(!world.isSpaceEmpty(new Box(box.minX,y,box.minZ,box.maxX,Math.min(y+1,box.minY),box.maxZ))) return true;
        }
        return false;
    }

    private static boolean falls(BlockState state) { return state.getBlock() instanceof FallingBlock || state.getBlock() instanceof BrushableBlock; }

    private boolean clearOnce(UUID session,UUID who,ServerWorld world,ChamberFrame frame,EntityDimensions size) {
        if(!cleared.computeIfAbsent(session,ignored -> new HashSet<>()).add(who)) return false;
        clear(session,world,frame,size); return true;
    }

    private static void clear(UUID session,ServerWorld world,ChamberFrame frame,EntityDimensions size) {
        int burning=0,dug=0;
        for(int y=5;y>=1;y--) for(int x=1;x<=5;x++) for(int z=1;z<=5;z++) {
            var pos=ChamberGeometry.localToWorld(frame,x,y,z); var state=world.getBlockState(pos);
            if((state.isIn(BlockTags.FIRE) || state.getBlock() instanceof FluidBlock && state.getFluidState().isIn(FluidTags.LAVA)) && remove(world,pos)) burning++;
        }
        var landing=ChamberReturnPlacement.candidates(frame).stream().filter(position -> safe(world,frame,position,size)).findFirst().orElse(null);
        if(landing==null) {
            int slot=java.util.stream.IntStream.range(0,25).boxed().min(Comparator.comparingInt(index -> cost(world,frame,index))).orElseThrow();
            landing=ChamberReturnPlacement.candidates(frame).get(slot);
            // 落點兩格，連同上方會跟著掉下來的沙子之類（中間隔著空格也算；不挖的話會把人埋住）。由上往下挖。
            int top=2;
            for(int y=3;y<=5;y++) {
                var state=world.getBlockState(cell(frame,slot,y));
                if(falls(state)) top=y; else if(!FallingBlock.canFallThrough(state)) break;
            }
            for(int y=top;y>=1;y--) if(dig(world,cell(frame,slot,y))) dug++;
        }
        var logger=org.slf4j.LoggerFactory.getLogger("quantumchamber");
        if(safe(world,frame,landing,size)) logger.info("艙內沒有安全的返還落點，已清出一個：移除岩漿與火 {} 格、挖開 {} 格（照常掉落）：session={} 世界={} 落點={}",
                burning,dug,session,world.getRegistryKey().getValue(),landing);
        else logger.warn("艙內沒有安全的返還落點，清理之後仍沒有：移除岩漿與火 {} 格、挖開 {} 格：session={} 世界={} 落點={}",burning,dug,session,world.getRegistryKey().getValue(),landing);
    }

    private static BlockPos cell(ChamberFrame frame,int slot,int y) { return ChamberGeometry.localToWorld(frame,1+slot%5,y,1+slot/5); }

    /** 挖這一欄的代價：地板站不住或會傷人、被實體（例如船）占住的最後才選；其次避開挖不動的方塊與有內容的方塊。 */
    private static int cost(ServerWorld world,ChamberFrame frame,int slot) {
        var floor=cell(frame,slot,0); var state=world.getBlockState(floor);
        int cost=hurts(state) || state.getCollisionShape(world,floor).isEmpty() ? 1000 : 0;
        if(!world.getEntityCollisions(null,new Box(cell(frame,slot,1)).stretch(0,1,0)).isEmpty()) cost+=1000;
        for(int y=1;y<=2;y++) {
            var pos=cell(frame,slot,y); var target=world.getBlockState(pos);
            if(target.getHardness(world,pos)<0) cost+=100;
            if(target.hasBlockEntity()) cost+=10;
        }
        return cost;
    }

    private static boolean remove(ServerWorld world,BlockPos pos) { return world.setBlockState(pos,Blocks.AIR.getDefaultState(),3); }

    /** 照原版掉落地挖掉一格。原版 {@code breakBlock} 先掉落再改方塊，寫入會被拒時不能呼叫（會多出一份）。 */
    private static boolean dig(ServerWorld world,BlockPos pos) {
        if(world.getBlockState(pos).isAir() || !ChamberProtectionService.get().mayMutate(world,pos)) return false;
        boolean broken=world.breakBlock(pos,true);
        if(hurts(world.getBlockState(pos))) remove(world,pos);
        return broken;
    }
}
