import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

/** Run with java scripts/ShopArt.java from the repo root. */
class ShopArt {
    static final File ROOT = new File("game-menu/src/main/resources/assets/eclipe_menu/textures");
    static final String[] CAPE = {
        "4333333334","3442222443","2244334422","2122442212","1222112221",
        "1221551221","1215665121","1156666511","1215665121","1221551221",
        "1322112231","2132222312","2213333122","3422222243","2344444432","1223333221"
    };
    static final int[] VIOLET = {0, 0xff160f3d,0xff382275,0xff7038cd,0xffbe84ff,0xff6cdbff,0xfffaffff};

    public static void main(String[] args) throws Exception {
        new File(ROOT,"gui/shop").mkdirs();
        new File(ROOT,"capes").mkdirs();
        var atlas = new BufferedImage(64,32,2);
        for (int y=0;y<17;y++) for(int x=0;x<22;x++) {
            int u = x >= 12 ? 21-x : Math.clamp(x-1,0,9);
            atlas.setRGB(x,y,VIOLET[CAPE[Math.max(0,y-1)].charAt(u)-'0']);
        }
        ImageIO.write(atlas,"png",new File(ROOT,"capes/cape-starfall.png"));
        var flat = new BufferedImage(64,64,2);
        for(int y=0;y<64;y++) for(int x=0;x<64;x++) flat.setRGB(x,y,-1);
        ImageIO.write(flat,"png",new File(ROOT,"gui/shop/white.png"));
        icon("cape-starfall",VIOLET,false,CAPE);
        icon("wings-aurora", new int[]{0,0xff39216c,0xff713bce,0xff4286f4,0xff44d7fa,0xffbbffff},true,
            "..............55","............5545","...........5444.",".........554335.",".......5544334..",".....55443334.4.",
            "....5443334234..","...5433342234...","..5443422334.3..",".543442233..3...","54344223..33....",
            "4344223333......","3422233..2......",".22233.22.......","..22322.........","...22...........");
        icon("hat-neon-kitty",new int[]{0,0xff2e1749,0xff6c3abd,0xffc84094,0xffff82c3,0xffb8ffff},false,
            ".44..........44.",".4344......4434.",".43334444443334.",".43325555552334.",".42222222222224.",
            ".22..........22.",".2............2.","2442........2442","43342......24334","45542......24554",
            "45542......24554","43342......24334","2442........2442",".22..........22.");
        icon("pet-ember", new int[]{0,0xff321930,0xffb23d26,0xfff06724,0xffffa538,0xffffecd4},false,
            ".11..........11.",".121........121.",".1331......1331.",".13444444444431.",".34444444444443.",
            ".34433333333443.","3343113333113433","3343113443113433",".35555411455553.","..355555555553..",
            "....23555532..55","....33555533.355","....33555533333.","....2233332222..","....11....11....");
        icon("badge-solstice", new int[]{0,0xff80304f,0xffd96a23,0xffffb535,0xffffeb8a,0xff3ddffc,0xffedffff},false,
            ".......4.......","......343......","......343......","..4..34443..4..","...434333434...","...343555343...",
            ".3343566553433.","444435655534444",".3343555553433.","...343555343...","...434333434...","..4..34443..4..",
            ".....23432.....","......343......",".......3.......");
    }

    static void icon(String id, int[] palette, boolean mirror, String... rows) throws IOException {
        var image = new BufferedImage(32,32,2);
        int scale = mirror ? 1 : 2;
        int top = (32-rows.length*scale)/2;
        for(int y=0;y<rows.length;y++) for(int x=0;x<rows[y].length();x++) {
            char c=rows[y].charAt(x);
            if(c=='.') continue;
            for(int dx=0;dx<scale;dx++) for(int dy=0;dy<scale;dy++) {
                int u = mirror ? 16+x : (32-rows[y].length()*scale)/2+x*scale+dx;
                int v = top+y*scale+dy;
                image.setRGB(u,v,palette[c-'0']);
                if(mirror) image.setRGB(31-u,v,palette[c-'0']);
            }
        }
        ImageIO.write(image,"png",new File(ROOT,"gui/shop/"+id+".png"));
    }
}
