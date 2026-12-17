package net.godwand.neoforge.crimson;

import net.godwand.config.GodWandConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.tags.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static net.godwand.neoforge.crimson.CrimsonRules.*;

/** A bounded queue per owner. Recheck the actual block, owner and permissions at execution time. */
final class CrimsonTerrain {
    private static final TagKey<Block> PROTECTED=TagKey.create(Registries.BLOCK,ResourceLocation.fromNamespaceAndPath("godwand","crimson_protected"));
    private static final TagKey<Block> ALLOW=TagKey.create(Registries.BLOCK,ResourceLocation.fromNamespaceAndPath("godwand","crimson_breakable"));
    private final ServerPlayer player;
    private final ServerLevel world;
    // Only stone identified in a built section at scan time may bypass the
    // natural-ground filter. Recheck its material if it changes in the queue.
    private static final int MASONRY=4;
    private record Entry(BlockPos pos,int due,int skill){}
    private final ArrayDeque<Entry> queue=new ArrayDeque<>();
    // Advance wide cuts in slabs so the far end cannot be lost when the work queue fills.
    private record Plane(Vec3 origin,Vec3 dir,Vec3 axis,int length,int half,int due,int row){}
    private Plane plane;
    private final ArrayDeque<Entry> fieldQueue=new ArrayDeque<>();
    private Barrage barrage;
    private Vec3 bladeNormal=Vec3.ZERO;
    private net.minecraft.world.entity.LivingEntity actor;
    private boolean allowTerrain=true;
    // A deck of slanting cuts. Each four-block height band has its own
    // direction. At a given y the skew is constant, so the shuffled chords
    // still cover every voxel once, with no outward-moving edge.
    static final class Barrage {
        final BlockPos base;
        final int r,span;
        final int[] deck,skew=new int[16];
        final boolean flip;
        int next;
        // A section palette is evidence of construction, not a per-block
        // provenance record. Cache once per cast, before the markers disappear.
        private final Map<Long,Boolean> buildings=new HashMap<>();
        private static boolean construction(BlockState s){
            return s.is(BlockTags.STONE_BRICKS)||s.is(BlockTags.PLANKS)||s.is(BlockTags.STAIRS)
                ||s.is(BlockTags.SLABS)||s.is(BlockTags.DOORS)||s.is(Blocks.GLASS)
                ||s.is(Blocks.GLASS_PANE)||s.is(Blocks.COBBLESTONE)||s.is(Blocks.MOSSY_COBBLESTONE)
                ||s.getBlock() instanceof StainedGlassBlock
                ||net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().endsWith("_concrete");
        }
        private boolean built(ServerLevel level,BlockPos pos){
            long key=net.minecraft.core.SectionPos.asLong(pos);
            Boolean cached=buildings.get(key);
            if(cached!=null)return cached;
            var chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
            if(chunk==null)return false;
            boolean result=chunk.getSection(level.getSectionIndex(pos.getY())).maybeHas(Barrage::construction);
            buildings.put(key,result);
            return result;
        }
        void offer(ServerLevel level,ArrayDeque<Entry> queue,BlockPos pos,BlockState state,Terrain preset){
            if(!material(state,preset,true))return;
            if(soil(state)){
                if(!stone(state)||!built(level,pos))return;
                queue.addLast(new Entry(pos,0,MASONRY));
            }else queue.addLast(new Entry(pos,0,3));
        }
        // Above the street cuts, shuffle four-storey slices across the whole
        // skyline. Skip empty sections and resume mid-slice on budget exhaustion.
        private int[] slices;
        private int nextSlice,cell;
        private final long seed;
        boolean towers(ServerLevel level,ArrayDeque<Entry> queue,long deadline,int limit,int tick,int duration){
            int minX=(base.getX()-r)>>4,minZ=(base.getZ()-r)>>4;
            int nx=((base.getX()+r)>>4)-minX+1,nz=((base.getZ()+r)>>4)-minZ+1;
            int low=base.getY()+16,high=Math.min(base.getY()+100,level.getMaxBuildHeight()-1);
            if(high<low)return true;
            int minBand=low>>2;
            if(slices==null){
                slices=new int[nx*nz*((high>>2)-minBand+1)];
                Random random=new Random(seed);
                for(int i=0;i<slices.length;i++){
                    int j=random.nextInt(i+1);
                    slices[i]=slices[j];slices[j]=i;
                }
            }
            Terrain preset=PRESET.get();
            // Meter the shuffled skyline as well as the street cuts. The edit
            // cap alone would erase a sparse building in a handful of ticks.
            int goal=scheduled(slices.length,tick,duration);
            for(int visits=0;nextSlice<goal;nextSlice++,cell=0){
                if(visits++>=512||queue.size()>=limit||System.nanoTime()>=deadline)return false;
                int slice=slices[nextSlice],x=minX+slice%nx,z=minZ+(slice/nx)%nz;
                int y=(minBand+slice/(nx*nz))*4;
                var chunk=level.getChunkSource().getChunkNow(x,z);
                if(chunk==null)continue;
                var section=chunk.getSection(level.getSectionIndex(y));
                if(section.hasOnlyAir())continue;
                while(cell<1024){
                    if(queue.size()>=limit||((cell&127)==0&&System.nanoTime()>=deadline))return false;
                    int i=cell++,dy=(i>>4)&3,by=y+dy;
                    if(by<low||by>high)continue;
                    int lane=((i>>6)+dy*((slice&2)==0?1:-1))&15;
                    int dx=(slice&1)==0?lane:i&15,dz=(slice&1)==0?i&15:lane;
                    var state=section.getBlockState(dx,by&15,dz);
                    if(state.isAir())continue;
                    int bx=x*16+dx,bz=z*16+dz,rx=bx-base.getX(),rz=bz-base.getZ();
                    if(rx*rx+rz*rz<=r*r)offer(level,queue,new BlockPos(bx,by,bz),state,preset);
                }
            }
            return nextSlice==slices.length;
        }
        static int scheduled(int count,int tick,int duration){
            return (count*Math.min(tick+1,duration)+duration-1)/duration;
        }
        Barrage(Vec3 centre,int radius,long seed){
            this.seed=seed; base=BlockPos.containing(centre);r=radius;span=r*2+1;
            var rng=new Random(seed);
            flip=rng.nextBoolean();
            deck=new int[span*4];
            for(int i=0;i<deck.length;i++){
                int j=rng.nextInt(i+1);
                deck[i]=deck[j];deck[j]=i;
            }
            for(int band=0;band<4;band++){
                int slope=(rng.nextBoolean()?1:-1)*(1+rng.nextInt(2));
                for(int k=0;k<4;k++)skew[band*4+k]=(k-1)*slope;
            }
        }
        void strike(int id,java.util.function.Consumer<BlockPos> sink){
            int band=id/span;
            boolean swap=((band&1)==0)!=flip;
            for(int y=band*4;y<band*4+4;y++){
                int cross=Math.floorMod(id%span+skew[y],span)-r;
                int edge=(int)Math.sqrt(r*r-cross*cross);
                for(int i=-edge;i<=edge;i++)
                    sink.accept(base.offset(swap?i:cross,y,swap?cross:i));
            }
        }
    }
    CrimsonTerrain(ServerPlayer p){player=p;world=p.serverLevel();}
    void clearDomain(){barrage=null;fieldQueue.clear();}
    void clear(){clearDomain();queue.clear();plane=null;}
    boolean empty(){return barrage==null&&fieldQueue.isEmpty()&&plane==null&&queue.isEmpty();}
    static CrimsonTerrain forEntity(ServerLevel level,net.minecraft.world.entity.LivingEntity entity,boolean allowTerrain){
        return new CrimsonTerrain(level,entity,allowTerrain);
    }
    private CrimsonTerrain(ServerLevel level,net.minecraft.world.entity.LivingEntity entity,boolean allowTerrain){
        player=entity instanceof ServerPlayer sp?sp:null;
        actor=entity;
        world=level;
        this.allowTerrain=allowTerrain;
    }
    private net.minecraft.world.entity.LivingEntity owner(){return actor!=null?actor:player;}
    void setAllowTerrain(boolean allow){this.allowTerrain=allow;}
    private boolean enabled(int skill){
        return allowTerrain&&BUDGET.get()>0&&PRESET.get()!=Terrain.COSMETIC&&(player==null||player.mayBuild())&&
            GodWandConfig.SERVER.terrain(switch(skill){
                case 0 -> REND.get()&&GodWandConfig.SERVER.rendTerrain;
                case 1 -> CLEAVE.get()&&GodWandConfig.SERVER.cleaveTerrain;
                case 2 -> WORLD.get()&&GodWandConfig.SERVER.worldSlashTerrain;
                default -> DOMAIN.get()&&GodWandConfig.SERVER.shrineTerrain;
            });
    }
    private void enqueue(Vec3 v,int due,int skill){
        if(queue.size()>=16384)return;
        var pos=BlockPos.containing(v);
        if(!world.isOutsideBuildHeight(pos)&&world.hasChunkAt(pos)&&!world.isEmptyBlock(pos))
            queue.addLast(new Entry(pos,due,skill));
    }
    void line(Vec3 origin,Vec3 dir,Vec3 axis,int length,int half,boolean big,int due){
        int skill=big?2:0;
        if(!enabled(skill))return;
        if(big){
            queue.removeIf(e->e.skill==2);
            bladeNormal=axis.cross(dir).normalize();
            plane=new Plane(origin,dir,axis,length,half,due,0);
            return;
        }
        // Sweep the visible plane, with an independent first contact for each lane.
        var contacts=new LinkedHashSet<BlockPos>();
        double reach=length;
        int lanes=Math.max(1,half*3);
        for(int i=0;i<=2*lanes;i++){
            int lane=(i+1)/2*(i%2==0?1:-1);
            double start=i==0?0:Math.min(1.8,reach*.4);
            Vec3 prev=null;
            for(double z=start;;z=Math.min(reach,z+.45)){
                double k=(z-start)/Math.max(.001,reach-start);
                double near=Math.clamp((14-z)/8.5,0.,1.);
                double radius=half*(.62+.38*k)*(1+.47*near*near*(3-2*near));
                Vec3 at=origin.add(dir.scale(z)).add(axis.scale(radius*lane/lanes));
                if(prev!=null){
                    // A diagonal step can cross the corner of a third chunk.
                    if(!world.hasChunkAt(BlockPos.containing(at))||!world.hasChunkAt(BlockPos.containing(prev))||
                       !world.hasChunkAt(BlockPos.containing(at.x,at.y,prev.z))||
                       !world.hasChunkAt(BlockPos.containing(prev.x,prev.y,at.z)))break;
                    var hit=world.clip(new net.minecraft.world.level.ClipContext(prev,at,
                        net.minecraft.world.level.ClipContext.Block.COLLIDER,
                        net.minecraft.world.level.ClipContext.Fluid.NONE,owner()));
                    if(hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK){
                        if(i==0)reach=Math.min(length,origin.distanceTo(hit.getLocation())+.06);
                        contacts.add(hit.getBlockPos());
                        break;
                    }
                }
                if(z>=reach)break;
                prev=at;
            }
        }
        // Chip the impact face along the cut, never bore through the next wall.
        var chips=new LinkedHashSet<BlockPos>();
        int spread=switch(PRESET.get()){case LIGHT->0;case NORMAL->1;default->2;};
        var normal=axis.cross(dir).normalize();
        for(var pos:contacts){
            if(Vec3.atCenterOf(pos).distanceToSqr(origin)<9)continue;
            for(int j=-spread;j<=spread;j++){
                var chip=BlockPos.containing(Vec3.atCenterOf(pos).add(normal.scale(j)));
                if(chip.getY()<Math.floor(owner().getY())&&dir.y>-.2)continue;
                if(!contacts.contains(chip)&&!world.isOutsideBuildHeight(chip)&&world.hasChunkAt(chip)&&!world.isEmptyBlock(chip))
                    chips.add(chip);
            }
        }
        for(var pos:chips)if(queue.size()<16384)queue.addFirst(new Entry(pos,due,0));
        for(var pos:contacts)if(queue.size()<16384)queue.addFirst(new Entry(pos,due,0));
    }
    private void advance(int now){
        var p=plane;
        if(p==null||now<p.due)return;
        if(!enabled(2)){plane=null;return;}
        // The whole tilted plane may enter terrain, including below the caster.
        int row=p.row;
        int band=switch(PRESET.get()){case LIGHT->1;case NORMAL->4;case DESTRUCTIVE->5;default->6;};
        // Cardinal cuts hit each voxel once without supersampling empty air.
        boolean cardinal=Math.max(Math.abs(p.dir.x),Math.abs(p.dir.z))>.999999
                &&Math.max(Math.max(Math.abs(p.axis.x),Math.abs(p.axis.z)),Math.abs(p.axis.y))>.999999;
        double step=cardinal?1.:.72;
        var unique=new HashSet<BlockPos>();
        var cursor=new BlockPos.MutableBlockPos();
        long until=System.nanoTime()+3_000_000L;
        for(int rows=0;rows<(cardinal?36:18)&&row<=p.length&&queue.size()<1280;rows++,row++){
            if(rows>0&&System.nanoTime()>=until)break;
            for(double along=row;along<row+1&&along<=p.length;along+=step){
                var mid=p.origin.add(p.dir.scale(along));
                // Work from the aim line out to both wings, alternating sides.
                for(int index=0;index<=2*Math.ceil(p.half/step);index++){
                    double j=Math.min(p.half,((index+1)/2)*step)*(index%2==0?1:-1);
                    var at=mid.add(p.axis.scale(j));
                    for(int k=-band;k<=band;k++){
                        double offset=k*.83;
                        var cell=cursor.set(at.x+bladeNormal.x*offset,at.y+bladeNormal.y*offset,at.z+bladeNormal.z*offset);
                        if(!world.isOutsideBuildHeight(cell)&&world.hasChunkAt(cell)&&!world.isEmptyBlock(cell)&&!unique.contains(cell)){
                            var block=cell.immutable();
                            unique.add(block);
                            queue.addLast(new Entry(block,now,2));
                        }
                    }
                }
            }
        }
        plane=row>p.length?null:new Plane(p.origin,p.dir,p.axis,p.length,p.half,p.due,row);
    }
    void grid(Vec3 at,Vec3 d,int side,int due){
        if(!enabled(1))return;
        Vec3 u=CrimsonNet.axis(d,0),v=u.cross(d);
        for(int x=-side/2;x<=side/2;x++)for(int y=-side/2;y<=side/2;y++){
            if(PRESET.get()==Terrain.LIGHT&&(x+y)%3!=0&&(x-y)%3!=0)continue;
            var face=at.add(d.scale(.1)).add(u.scale(x)).add(v.scale(y));
            int depth=PRESET.get().ordinal()>=Terrain.DESTRUCTIVE.ordinal()?8:PRESET.get()==Terrain.NORMAL?5:1;
            for(int z=0;z<depth;z++)enqueue(face.add(d.scale(z)),due,1);
        }
    }
    void domain(Vec3 centre,int r,int tick){
        if(!enabled(3)){clearDomain();return;}
        if(tick==0)barrage=new Barrage(centre,r,owner().getUUID().getLeastSignificantBits()^world.getGameTime());
        if(barrage==null)return;
        var b=barrage;
        int quota=b.deck.length*switch(PRESET.get()){
            case LIGHT->55; case NORMAL,DESTRUCTIVE,CATASTROPHIC->100;default->0;
        }/100;
        // Leave time for the last group to drain, even on short casts.
        int duration=Math.min(Math.max(1,GodWandConfig.SERVER.shrineDomainTicks*3/4),
            switch(PRESET.get()){case CATASTROPHIC->80;case DESTRUCTIVE->100;default->120;});
        int goal=Barrage.scheduled(quota,tick,duration);
        // Never pay back a backlog in one frame. Reject soil before queueing it.
        long until=System.nanoTime()+3_500_000L;
        // Reserve space for upper floors from the first tick, even on a dense street.
        boolean upperDone=b.towers(world,fieldQueue,System.nanoTime()+1_400_000L,
            b.next>=quota?1536:Math.min(1024,fieldQueue.size()+512),tick,duration);
        int chords=0;
        while(b.next<Math.min(goal,quota)&&fieldQueue.size()<1536&&chords++<24){
            if(chords>1&&System.nanoTime()>=until)break;
            b.strike(b.deck[b.next++],pos->{
                // Discard air before allocating queue entries. Never load a chunk.
                if(world.isOutsideBuildHeight(pos)||!world.hasChunkAt(pos))return;
                var state=world.getBlockState(pos);
                if(!state.isAir())b.offer(world,fieldQueue,pos,state,PRESET.get());
            });
        }
        if(b.next>=quota&&upperDone)barrage=null;
    }
    private static boolean stone(BlockState state){
        return state.is(BlockTags.BASE_STONE_OVERWORLD)||state.is(BlockTags.BASE_STONE_NETHER)||state.is(Blocks.END_STONE);
    }
    static boolean soil(BlockState state){
        return state.is(BlockTags.DIRT)||state.is(BlockTags.SAND)||state.is(Blocks.GRAVEL)
            ||stone(state);
    }
    // Only known furniture can bypass block-entity protection. Never blanket-delete machines.
    private static boolean furniture(BlockState s){
        var b=s.getBlock();
        return b instanceof BedBlock||b instanceof ChestBlock||b instanceof BarrelBlock
            ||b instanceof AbstractFurnaceBlock||b instanceof ShulkerBoxBlock||b instanceof SignBlock
            ||b instanceof BannerBlock||b instanceof SkullBlock||b instanceof HopperBlock
            ||b instanceof DispenserBlock||b instanceof BrewingStandBlock||b instanceof LecternBlock
            ||s.is(Blocks.ENCHANTING_TABLE)||b instanceof CampfireBlock||b instanceof BellBlock
            ||b instanceof JukeboxBlock||b instanceof DecoratedPotBlock||b instanceof EnderChestBlock;
    }
    static boolean material(BlockState s,Terrain preset){
        return material(s,preset,false);
    }
    private static boolean material(BlockState s,Terrain preset,boolean shrine){
        if(s.isAir()||!s.getFluidState().isEmpty()||s.is(PROTECTED)||s.is(BlockTags.PORTALS)
                ||s.is(Blocks.BEDROCK)||s.is(Blocks.BARRIER)||s.is(Blocks.END_PORTAL_FRAME)||s.is(Blocks.STRUCTURE_VOID)
                ||s.is(Blocks.MOVING_PISTON)||s.is(Blocks.PISTON_HEAD)||s.is(Blocks.PISTON)||s.is(Blocks.STICKY_PISTON))return false;
        if(preset==Terrain.COSMETIC)return false;
        if(s.hasBlockEntity())return preset!=Terrain.LIGHT&&furniture(s);
        if(s.is(BlockTags.LEAVES)||s.is(BlockTags.LOGS)||s.is(BlockTags.FLOWERS)||s.is(Blocks.GLASS)||
            s.getBlock() instanceof StainedGlassBlock||s.is(Blocks.GLASS_PANE)||s.is(Blocks.SHORT_GRASS)||s.is(Blocks.TALL_GRASS))return true;
        if(preset==Terrain.LIGHT)return false;
        if(shrine && (s.is(Blocks.SHROOMLIGHT)||s.is(Blocks.TARGET)||s.is(BlockTags.WOOL)||s.is(Blocks.VINE)))return true;
        return s.is(BlockTags.MINEABLE_WITH_PICKAXE)||s.is(BlockTags.MINEABLE_WITH_AXE)||s.is(BlockTags.MINEABLE_WITH_SHOVEL)||s.is(ALLOW)||s.is(BlockTags.BASE_STONE_OVERWORLD)||s.is(BlockTags.BASE_STONE_NETHER)||
            s.is(BlockTags.DIRT)||s.is(BlockTags.PLANKS)||s.is(BlockTags.SAND)||s.is(BlockTags.STAIRS)||s.is(BlockTags.SLABS)||
            s.is(BlockTags.STONE_BRICKS)||s.is(Blocks.COBBLESTONE)||s.is(Blocks.GRAVEL)||s.is(Blocks.END_STONE)||
            s.is(BlockTags.COAL_ORES)||s.is(BlockTags.IRON_ORES)||s.is(BlockTags.COPPER_ORES)||s.is(BlockTags.GOLD_ORES)||
            s.is(BlockTags.DIAMOND_ORES)||s.is(BlockTags.LAPIS_ORES)||s.is(BlockTags.EMERALD_ORES)||s.is(BlockTags.REDSTONE_ORES);
    }
    void tick(int now){
        if(!GodWandConfig.SERVER.terrainDamage||PRESET.get()==Terrain.COSMETIC||BUDGET.get()==0){clear();return;}
        if(!allowTerrain){clear();return;}
        advance(now);
        if(!enabled(3))clearDomain();
        // One edit pool per tick. Extra burst capacity cannot spill into Shrine.
        int shared=BUDGET.get(),burst=WORLD_BURST.get();
        int remaining=shared;
        var head=queue.peekFirst();
        boolean fast=head!=null&&head.skill==2&&head.due<=now&&burst>0;
        boolean shrineOnly=head==null&&!fieldQueue.isEmpty()&&SHRINE_BURST.get()>0;
        if(fast)remaining=burst;
        else if(shrineOnly)remaining=SHRINE_BURST.get();
        long deadline=System.nanoTime()+(fast?8_000_000L:shrineOnly?6_000_000L:2_500_000L);
        int chips=0, fractures=0;
        BlockPos firstBreak=null;
        for(int scan=0;scan<1536&&remaining>0;scan++){
            if(scan>0&&(scan&15)==0&&System.nanoTime()>=deadline)break;
            Entry entry=queue.peekFirst();
            if(fast&&(entry==null||entry.skill!=2||entry.due>now))break;
            if(entry!=null&&entry.due<=now)queue.removeFirst();
            else if((entry=fieldQueue.pollFirst())==null)break;
            var pos=entry.pos;
            if(!enabled(entry.skill)||world.isOutsideBuildHeight(pos)||!world.getWorldBorder().isWithinBounds(pos)||
                    !world.hasChunkAt(pos)||(player!=null&&!world.mayInteract(player,pos)))continue;
            var state=world.getBlockState(pos);
            if(entry.skill==MASONRY&&!stone(state))continue;
            if((entry.skill==3&&soil(state))||!material(state,PRESET.get(),entry.skill>=3)||state.getDestroySpeed(world,pos)<0)continue;
            if(player!=null&&!net.godwand.neoforge.DomainSkills.breakCheck.allow(world,pos,state,player))continue;
            // A break callback can change server settings during this very tick.
            if(!allowTerrain||!GodWandConfig.SERVER.terrainDamage){clear();return;}
            if(!enabled(entry.skill)||world.getBlockState(pos)!=state)continue;
            if(state.hasBlockEntity()){
                // Use vanilla removal for inventory callbacks. Portable storage packs items in the drop.
                if(!world.destroyBlock(pos,DROPS.get()||state.getBlock() instanceof ShulkerBoxBlock
                        ||state.getBlock() instanceof DecoratedPotBlock,owner()))continue;
            }else if(!DROPS.get()){
                if(!world.setBlock(pos,Blocks.AIR.defaultBlockState(),3))continue;
                // The silent bulk path samples a few actual materials. destroyBlock
                // already sends its own break event, so never duplicate it below.
                if(chips<5&&world.random.nextInt(4)==0){
                    world.sendParticles(new net.minecraft.core.particles.BlockParticleOption(
                            net.minecraft.core.particles.ParticleTypes.BLOCK,state),
                            pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,5,.26,.24,.26,.085);
                    chips++;
                }
            }else if(!world.destroyBlock(pos,DROPS.get(),owner()))continue;
            // Only confirmed Shrine removals seed a plume. Sample two separated
            // sites per flush, even when several hundred blocks are removed.
            if(entry.skill>=3 && fractures<2 && (firstBreak==null || firstBreak.distSqr(pos)>64)){
                firstBreak=pos;
                fractures++;
                Vec3 point=Vec3.atCenterOf(pos);
                var fx=new CrimsonNet.Fx(CrimsonNet.Kind.FRACTURE,owner().getId(),point,Vec3.ZERO,
                    0,0,pos.hashCode() ^ (int)world.getGameTime(),0);
                for(var viewer:world.players())if(viewer.distanceToSqr(point)<128*128)
                    net.godwand.platform.Services.NETWORK.sendToPlayer(viewer,fx);
            }
            remaining--;
        }
    }
}
