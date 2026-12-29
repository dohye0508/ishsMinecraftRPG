package quasar;

import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.block.data.BlockData;
import org.bukkit.generator.*;

final class SpaceGenerator extends ChunkGenerator {
    private final BlockData[] palette = new BlockData[Scene.TYPES.length+LabSnapshot.PALETTE.length];
    private final TesseractScene lattice=new TesseractScene();
    private final Map<Long,List<Voxel>> byChunk = new LinkedHashMap<>();
    record Voxel(int x,int y,int z,int id) {}
    record Section(int x,int z,List<Voxel> voxels) {}

    // Prepare all block data on the server thread once. Generation can run on another thread.
    SpaceGenerator(){
        Scene scene = new Scene();
        for(int z=Scene.Z0;z<=Scene.Z1;z++) for(int x=Scene.X0;x<=Scene.X1;x++) {
            List<Voxel> list=null;
            for(int y=Scene.Y0;y<=Scene.Y1;y++){
                int id=scene.get(x,y,z);
                if(id==0)continue;
                if(palette[id]==null)palette[id]=Bukkit.createBlockData("minecraft:"+Scene.TYPES[id]);
                if(list==null)list=byChunk.computeIfAbsent(key(x>>4,z>>4),k->new ArrayList<>());
                list.add(new Voxel(x,y,z,id));
            }
        }
        int side=TesseractScene.PERIOD;
        for(int x=0;x<side;x++)for(int y=0;y<side;y++)for(int z=0;z<side;z++){
            int id=lattice.get(x,y,z);
            if(id!=0 && palette[id]==null)palette[id]=Bukkit.createBlockData("minecraft:"+LabSnapshot.data(id));
        }
    }
    private static long key(int x,int z){return ((long)x<<32) | (z&0xffffffffL);}
    Queue<Section> sections(){
        Queue<Section> result=new ArrayDeque<>();
        for(List<Voxel> blocks:byChunk.values()){
            Voxel first=blocks.getFirst();
            result.add(new Section(first.x>>4,first.z>>4,blocks));
        }
        return result;
    }
    Material expected(Voxel v){return palette[v.id].getMaterial();}
    @Override public void generateNoise(WorldInfo info,Random random,int cx,int cz,ChunkData chunk){
        List<Voxel> list=byChunk.get(key(cx,cz));
        if(list!=null)for(Voxel v:list)chunk.setBlock(v.x&15,v.y,v.z&15,palette[v.id]);
        int ox=cx*16-TesseractScene.CX,oz=cz*16-TesseractScene.CENTER_Z,r=TesseractScene.EXTENT;
        if(ox< -r || ox>=r || oz< -r || oz>=r)return;
        for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            // Cache only the tile. A full 384-cube of boxed voxels is unnecessary.
            for(int y=chunk.getMinHeight();y<chunk.getMaxHeight();y++){
                int id=lattice.get(ox+x,y-TesseractScene.DECK,oz+z);
                if(id!=0)chunk.setBlock(x,y,z,palette[id]);
            }
        }
    }
    @Override public Location getFixedSpawnLocation(World world,Random random){return entry(world);}
    static Location entry(World w){return new Location(w,.5,Scene.FLOOR,.5,0,-1.5f);}
    @Override public BiomeProvider getDefaultBiomeProvider(WorldInfo info){
        return new BiomeProvider(){
            public Biome getBiome(WorldInfo w,int x,int y,int z){return Biome.THE_VOID;}
            public List<Biome> getBiomes(WorldInfo w){return List.of(Biome.THE_VOID);}
        };
    }
}
