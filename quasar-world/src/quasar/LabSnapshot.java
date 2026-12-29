package quasar;

/** 19 x 5 x 9 survey of Earth Science Lab I, starting at 271 -30 105.
 * Stored as geometry only. A solid cabinet takes the place of the storage chest. */
final class LabSnapshot {
    static final String[] PALETTE={
        "air",
        "bricks",
        "smooth_stone",
        "light_gray_concrete",
        "polished_diorite",
        "white_concrete",
        "water_cauldron[level=3]",
        "quartz_block",
        "mangrove_planks",
        "smooth_quartz",
        "dark_oak_stairs[facing=west,half=bottom,shape=straight,waterlogged=false]",
        "mangrove_slab[type=top,waterlogged=false]",
        "dark_oak_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]",
        "stripped_dark_oak_wood[axis=y]",
        "dark_oak_door[facing=north,half=lower,hinge=left,open=false,powered=false]",
        "dark_oak_door[facing=north,half=lower,hinge=left,open=true,powered=false]",
        "tinted_glass",
        "red_carpet",
        "gray_concrete",
        "light_blue_stained_glass",
        "dark_oak_door[facing=north,half=upper,hinge=left,open=false,powered=false]",
        "glass",
        "dark_oak_door[facing=north,half=upper,hinge=left,open=true,powered=false]",
        "sea_lantern"
    };
    private static final String[] ROWS={
        "BBBBBBBBBBBBBBBBBBB",
        "CDDDDDDDDDDDDDDDDDC",
        "CDEEEEEEEEEEEEEEEDC",
        "CDEEEEEEEEEEEEEEEDC",
        "CDEEEEEEEEEEEEEEEDC",
        "CDEEEEEEEEEEEEEEEDC",
        "CDEEEEEEEEEEEEEEEDC",
        "CDDDDDDDDDDDDDDDDDC",
        "CCCCCCCCCCCCCCCCCCC",
        "FFFFBFFFFBFFFFBFFFF",
        "FGHHHHGHHHHGHHHHGHF",
        "FIAAAAAAAAAAAAAAAJF",
        "FAKLLMKLLMKLLMAAAJF",
        "FAALLAALLAALLAAAAJF",
        "FAKLLMKLLMKLLMAAAJF",
        "FAAAAAAAAAAAAAAAAAF",
        "FAAAAAAAAAAAAAAAAAF",
        "INONIIIIIIIIIIINPNI",
        "FQQFBFQQFBFQQFBFQQF",
        "FARRRRARRRRARRRRARF",
        "SAAAAAAAAAAAAAAAATF",
        "JAAAAAAAAAAAAAAAATF",
        "JAAAAAAAAAAAAAAAATF",
        "JAAAAAAAAAAAAAAAATF",
        "SAAAAAAAAAAAAAAAAAF",
        "FAAAAAAAAAAAAAAAAAF",
        "FNUNVVVNVVVNVVVNWNF",
        "FQQFBFQQFBFQQFBFQQF",
        "FAAAAAAAAAAAAAAAAAF",
        "SAAAAAAAAAAAAAAAAAF",
        "JAAAAAAAAAAAAAAAAAF",
        "JAAAAAAAAAAAAAAAAAF",
        "JAAAAAAAAAAAAAAAAAF",
        "SAAAAAAAAAAAAAAAAAF",
        "FAAAAAAAAAAAAAAAAAF",
        "FNVNVVVNVVVNVVVNVNF",
        "JJJJJJJJJJJJJJJJJJJ",
        "FFFFFFFFFFFFFFFFFFF",
        "FXFFFXFFFXFFFXFFFXF",
        "FFFFFFFFFFFFFFFFFFF",
        "FFFFFFFFFFFFFFFFFFF",
        "FFFFFFFFFFFFFFFFFFF",
        "FXFFFXFFFXFFFXFFFXF",
        "FFFFFFFFFFFFFFFFFFF",
        "FFFFFFFFFFFFFFFFFFF"
    };
    static int at(int x,int y,int z){
        int id=ROWS[(y+1)*9+z+4].charAt(x+9)-'A';
        return id==0?Scene.AIR:Scene.TYPES.length+id;
    }
    static String data(int id){
        return id<Scene.TYPES.length?Scene.TYPES[id]:PALETTE[id-Scene.TYPES.length];
    }
    private LabSnapshot(){}
}
