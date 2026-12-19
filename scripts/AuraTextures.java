import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import static java.lang.Math.*;

/** Run java scripts/AuraTextures.java from the repository root. Atlas tiles are addressed by AuraMesh. */
class AuraTextures {
    static final File OUT = new File("game-menu/src/main/resources/assets/eclipe_menu/textures/gui/aura");
    static final int N = 256;
    static final BufferedImage atlas = image(N * 4);
    static final Color white = Color.WHITE, silver = new Color(192,192,208), edge = new Color(176,176,176);
    static BufferedImage image(int n) { return new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB); }

    static void shape(Graphics2D g, Shape p, boolean dark, float width) {
        g.setColor(dark ? edge : silver);
        g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(p);
        g.setColor(dark ? Color.BLACK : white);
        g.fill(p);
    }

    static Polygon star(int x, int y, int r) {
        Polygon p = new Polygon();
        for (int i = 0; i < 8; i++) {
            double a = i * PI / 4, s = i % 2 == 0 ? r : r * .25;
            p.addPoint(x + (int) (s * cos(a) * .77), y + (int) (s * sin(a)));
        }
        return p;
    }

    static void ring(Graphics2D g, int r, float width, boolean dark) {
        var circle = new Ellipse2D.Double(128-r,128-r,2*r,2*r);
        g.setColor(dark ? edge : new Color(248,248,255,74));
        g.setStroke(new BasicStroke(width + (dark ? 2 : 5)));
        g.draw(circle);
        g.setColor(dark ? Color.BLACK : white);
        g.setStroke(new BasicStroke(width));
        g.draw(circle);
    }

    static BufferedImage tile(int kind, boolean dark) {
        var im = image(N);
        var g = im.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        switch (kind) {
            case 0 -> shape(g, star(128,128,117), dark, 12);
            case 1 -> {
                var feather = new Path2D.Double();
                feather.moveTo(53,209);
                feather.curveTo(54,109,135,40,212,12);
                feather.curveTo(210,51,205,75,190,97);
                feather.lineTo(159,112); feather.lineTo(187,107);
                feather.quadTo(173,145,132,160); feather.lineTo(158,155);
                feather.quadTo(127,201,53,209);
                shape(g, feather, dark, 8);
                g.setColor(dark ? edge : silver);
                g.setStroke(new BasicStroke(5));
                g.draw(new QuadCurve2D.Double(32,243,106,126,190,42));
                for (int k = 0; k < 7; k++) {
                    int x = 66 + k * 15, y = 193 - k * 19;
                    g.setStroke(new BasicStroke(2));
                    g.drawLine(x,y,x+29,y-12);
                    g.drawLine(x,y,x-1,y-29);
                }
            }
            case 2, 5 -> {
                for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
                    double u = x/255., v = y/255., d = abs(v-.5)*2;
                    int rgb = dark ? 0x080808 : 0xffffff;
                    double a;
                    if (kind == 2) {
                        double wave = sin(2*PI*u);
                        a = d < .46 ? .9 : exp(-6*(d-.46));
                        if (abs(d-.50-.035*wave)<.035 || abs(d-.82+.07*wave)<.016) {
                            rgb = dark ? 0xb0b0b0 : 0xffffff; a = .96;
                        } else if (d < .38) rgb = dark ? (d < .22 ? 0 : 0x181818) : (d < .22 ? 0xffffff : 0xe8e8f0);
                        a *= .89+.11*cos(4*PI*u+v*3);
                    } else if (!dark) {
                        a = pow(v,1.55)*exp(-10*abs(u-.5));
                    } else {
                        double r = hypot(u-.5,v-.5);
                        double dx = u + .09*sin(v*18+u*5)+.03*sin(29*u+v*24);
                        double dy = v + .11*sin(10*u+5*v)+.04*cos(16*u-21*v);
                        double fog = sin(12*dx+7*dy)+cos(16*dy-8*dx)+.45*sin(25*dx+24*dy)+.23*cos(53*dy);
                        a = pow(max(0,1-2*r),1.25)*(.62+.145*fog);
                        rgb = fog > .7 ? 0x181818 : 0;
                    }
                    im.setRGB(x,y,((int)(255*a)<<24)|rgb);
                }
            }
            case 3,4 -> {
                ring(g,119,4,dark); ring(g,112,2,dark);
                ring(g,kind==3?95:83,3,dark);
                if (kind==4) { ring(g,76,2,dark); ring(g,48,2,dark); }
                for(int i=0;i<32;i++) {
                    if(i%4==0) shape(g,star(128, kind==3?24:30, kind==3?15:12),dark,3);
                    else if(kind==4) {
                        var rune = new Path2D.Double();
                        rune.moveTo(124,36); rune.lineTo(124,23);
                        rune.lineTo(132, i%2==0?31:25); rune.lineTo(127,36);
                        if(i%3==0) rune.lineTo(133,36);
                        g.setColor(dark ? edge : silver); g.setStroke(new BasicStroke(4)); g.draw(rune);
                        g.setColor(dark ? Color.BLACK : white); g.setStroke(new BasicStroke(2)); g.draw(rune);
                    }
                    if(kind==4 && i%8==0) {
                        var diamond = new Polygon(new int[]{128,153,128,103}, new int[]{56,104,118,104},4);
                        g.setColor(dark ? edge : white);
                        g.setStroke(new BasicStroke(2)); g.draw(diamond);
                        shape(g, star(128,83,13),dark,3);
                    }
                    g.rotate(PI/16,128,128);
                }
            }
        }
        g.dispose();
        return im;
    }

    static void icon(String name, int index) throws Exception {
        var icon = image(32);
        var g = icon.createGraphics();
        g.scale(2,2);
        g.setColor(new Color(192,132,252));
        if(index==0) {
            g.fillRect(2,8,12,7); g.fillRect(1,5,14,3);
            g.setColor(new Color(120,48,193)); g.fillRect(2,8,12,1);
            g.setColor(white); g.fillRect(7,5,2,10); g.drawRect(4,2,3,2); g.drawRect(8,2,3,2);
        } else if (index==1) {
            g.setColor(white); g.drawRect(5,2,5,7); g.drawRect(4,3,7,6);
            g.setColor(new Color(192,132,252)); g.fillRect(2,7,12,8);
            g.setColor(new Color(35,14,60)); g.fillRect(7,9,2,4);
        } else {
            g.setColor(new Color(34,197,94)); g.fillOval(0,0,16,16);
            g.setColor(white); g.setStroke(new BasicStroke(2));
            g.drawLine(4,8,7,11); g.drawLine(7,11,12,5);
        }
        g.dispose();
        ImageIO.write(icon,"png",new File(OUT,name+".png"));
    }

    public static void main(String[] args) throws Exception {
        OUT.mkdirs();
        String[] parts = {"star","feather","energy","halo","circle","beam"};
        for (int i=0;i<12;i++) {
            var image = tile(i%6,i>=6);
            String name = (i>=6?"shadow_":"celestial_")+(i==11?"smoke":parts[i%6]);
            ImageIO.write(image,"png",new File(OUT,name+".png"));
            atlas.getRaster().setRect(i%4*N,i/4*N,image.getRaster());
        }
        ImageIO.write(atlas,"png",new File(OUT,"atlas.png"));
        icon("redeem_gift",0); icon("cosmetic_lock",1); icon("redeem_success",2);
    }
}
