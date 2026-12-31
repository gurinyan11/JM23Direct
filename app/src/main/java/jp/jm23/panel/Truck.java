package jp.jm23.panel;

import java.util.ArrayList;
import java.util.Arrays;

/** Tiny shaded mesh rendered into a pixel sprite only when the pose changes.
 * Wheel centres and body use exactly the same camera and transform. */
final class Truck {
    static final int SIZE=176, MID=SIZE/2;
    private static final int NIGHT=0xff021019, GLASS=0xff04232f, DARK=0xff073d4e,
        DEEP=0xff126075, BLUE=0xff19889c, SEA=0xff22aeba, CYAN=0xff4adeda,
        ICE=0xff96f9ef, LIGHT=0xffd3fffa;
    final int[] pixels=new int[SIZE*SIZE];
    private final float[] depth=new float[pixels.length];
    final float[][] hub=new float[4][3]; // FL, FR, RL, RR
    private final Pose pose=new Pose();
    private final ArrayList<float[]> faces=new ArrayList<>();
    private final ArrayList<Integer> shades=new ArrayList<>();
    private final float[] a=new float[3], b=new float[3], c=new float[3];
    private double lastRoll=Double.NaN, lastPitch;
    int revision;
    private void face(int color,float... points) {
        faces.add(points);
        shades.add(color);
    }
    private void box(int side,int top,int back,float l,float r,float y,float h,float z,float f) {
        face(back,l,y,z, r,y,z, r,h,z, l,h,z);
        face(side,r,y,z, r,y,f, r,h,f, r,h,z);
        face(top,l,h,z, r,h,z, r,h,f, l,h,f);
        face(NIGHT,l,y,z, r,y,z, r,y,f, l,y,f);
    }
    private void rear(int color,float x,float y,float w,float h,float z) {
        face(color,x,y,z, x+w,y,z, x+w,y+h,z, x,y+h,z);
    }
    // Cylinders along the axle or perpendicular to the tailgate.
    private void disc(boolean spare,int cap,int rim,float x,float y,float z,float radius,float width) {
        for(int i=0;i<32;i++){
            double t=i*Math.PI/16, n=(i+1)*Math.PI/16;
            float u=(float)(radius*Math.cos(t)), v=(float)(radius*Math.sin(t));
            float s=(float)(radius*Math.cos(n)), w=(float)(radius*Math.sin(n));
            int edge = rim==NIGHT && v>radius*.58f ? (i%2==0?DARK:GLASS) : rim;
            if(spare) {
                face(cap,x,y,z, x+u,y+v,z, x+s,y+w,z);
                face(edge,x+u,y+v,z, x+s,y+w,z, x+s,y+w,z+width, x+u,y+v,z+width);
            } else {
                face(cap,x,y,z, x,y+v,z+u, x,y+w,z+s);
                face(edge,x,y+v,z+u, x,y+w,z+s, x-width,y+w,z+s, x-width,y+v,z+u);
                face(NIGHT,x-width,y,z, x-width,y+v,z+u, x-width,y+w,z+s);
            }
        }
    }
    // Each horizontal section has a flat tailgate, rounded corners and a
    // shoulder. Taper the glass and roof independently from the lower body.
    private float[] section;
    private void band(float y,float w,float z,float f,float radius,int back,int bevel,int side) {
        float h=radius*.29f;
        float[] ring={-w,y,f-radius, -w,y,z+radius, -w+h,y,z+h, -w+radius,y,z,
            w-radius,y,z, w-h,y,z+h, w,y,z+radius, w,y,f-radius,
            w-h,y,f-h,w-radius,y,f, -w+radius,y,f,-w+h,y,f-h};
        if(section!=null) for(int i=0;i<12;i++) {
            int j=i*3,k=(j+3)%36;
            face(i==3?back:i==6?side:bevel,section[j],section[j+1],section[j+2],
                 section[k],section[k+1],section[k+2],ring[k],y,ring[k+2],ring[j],y,ring[j+2]);
        }
        section=ring;
    }
    private void cap(int color) {
        for(int j=0;j<36;j+=3) {
            int k=(j+3)%36;
            face(color,0,section[1],(section[11]+section[29])/2,section[j],section[1],section[j+2],
                 section[k],section[1],section[k+2]);
        }
        section=null;
    }
    private void cabin() {
        band(7,31,-66,37,6,0,0,0);
        band(11,30,-65.4f,34,6,ICE,LIGHT,CYAN);
        band(29,27,-61,15,7,ICE,CYAN,SEA);
        band(34,25,-59,10,7,ICE,LIGHT,CYAN);
        band(37,22,-56,8,7,LIGHT,LIGHT,ICE);
        band(38,19,-52,5,6,LIGHT,LIGHT,LIGHT);
        cap(ICE);
        // Two shallow roof pressings. Keep the curved rim brighter than the crown.
        for(int x:new int[]{-15,15})
            face(LIGHT,x-1,38.3f,-48,x+1,38.3f,-48,x+1,38.3f,2,x-1,38.3f,2);
        // Rounded backlight and rubber seal, following the rake of the tailgate.
        for(int i=0;i<=1;i++) {
            float w=26-i,b=9+1.5f*i,t=33-1.5f*i;
            int tone=i==0?NIGHT:GLASS;
            float z=-66.5f-i*.4f;
            face(tone,-w+2,b,z, w-2,b,z, w,b+2,z+.45f, w-2,t-5,z+4,
                 w-4,t-2,z+4.8f,w-8,t,z+5.3f,-w+8,t,z+5.3f,-w+4,t-2,z+4.8f,
                 -w+2,t-5,z+4,-w,b+2,z+.45f);
        }
        face(DARK,-23,14,-66.7f,-23,19,-65.5f,-11,30,-63,-5,30,-63);
        face(DEEP,-22,23,-65,-22,25,-64.6f,-17,30,-63,-14,30,-63);
        face(DARK,6,12,-67,12,12,-67,22,22,-64.9f,22,28,-63.6f);
        face(CYAN,-8,33,-61.6f,8,33,-61.6f,7,34,-61,-7,34,-61);
        // Fixed rear quarter glass, B-pillar, front door and mirror.
        face(NIGHT,30.6f,11,-57,30.6f,11,-22,26.9f,32,-22,26.9f,32,-47,
             27.4f,30,-51,28,26,-54);
        face(NIGHT,30.6f,11,-18,30.6f,11,29,30,15,27,27.3f,30,11,26.9f,32,6,26.9f,32,-18);
        face(DARK,30.7f,13,-51,30.7f,13,-44,27.5f,30,-28,27.5f,30,-35);
        face(GLASS,30.7f,13,-16,30.7f,13,25,27.5f,30,7,27.5f,30,-16);
        face(DARK,31,13,-13,31,13,-6,27.8f,30,8,27.8f,30,1);
        box(DARK,ICE,CYAN,30,38,10,16,22,26);
        face(GLASS,32.4f,2,-16,32.4f,2,-8,32.4f,4,-8,32.4f,4,-16);
        for(int z:new int[]{-20,31}) face(BLUE,33,-12,z,32,7,z,32,7,z+1,33,-12,z+1);
    }
    Truck() {
        box(GLASS,DARK,GLASS,-26,26,-26,-11,-61,62);
        band(-20,30,-65,63,7,0,0,0);
        band(-17,33,-68,66,7,DARK,DEEP,DARK);
        band(-13,33,-68,66,7,DEEP,BLUE,DEEP);
        band(-11,32,-66,65,6,SEA,CYAN,SEA);
        band(-8,32,-66,65,6,BLUE,SEA,BLUE);
        band(-3,32,-66,65,6,SEA,CYAN,SEA);
        band(5,31.8f,-66,64,6,CYAN,ICE,SEA);
        band(8,31,-66,60,6,ICE,LIGHT,CYAN);
        cap(ICE);
        cabin();
        for(int sign:new int[]{-1,1}) {
            float x=sign*26;
            face(GLASS,x-4,-11,-67,x+4,-11,-67,x+4,4,-66,x+2,7,-66,x-2,7,-66,x-4,4,-66);
            rear(BLUE,x-3,-10,6,6,-67.4f);
            rear(LIGHT,x-3,-3,6,3,-67.3f);
            rear(ICE,x-3,1,6,4,-67.1f);
        }
        rear(GLASS,-21,1,8,3,-66.4f);
        rear(ICE,-8,-19,16,5,-68.5f);
        for(int z:new int[]{46,-46}) {
            // Arched fender flare and both wheels.
            for(int i=0;i<12;i++) {
                double t=i*Math.PI/12, n=(i+1)*Math.PI/12;
                float u=(float)Math.cos(t),v=(float)Math.sin(t);
                float s=(float)Math.cos(n),w=(float)Math.sin(n);
                face(DEEP,36,-23+16*v,z+16*u,36,-23+16*w,z+16*s,36,-23+19*w,z+19*s,36,-23+19*v,z+19*u);
                face(SEA,31,-23+19*v,z+19*u,31,-23+19*w,z+19*s,36,-23+19*w,z+19*s,36,-23+19*v,z+19*u);
            }
            for(int x:new int[]{-24,35}) {
                disc(false,NIGHT,NIGHT,x,-23,z,15,11);
                if(x<0) continue;
                disc(false,BLUE,GLASS,x+.4f,-23,z,9,1);
                disc(false,GLASS,DARK,x+.8f,-23,z,7,1);
                disc(false,ICE,DEEP,x+1.2f,-23,z,3,1);
                for(int j=0;j<5;j++){
                    double t=j*2*Math.PI/5;
                    face(SEA,x+1.1f,-23,z,x+1.1f,-23+(float)Math.cos(t)*8,z+(float)Math.sin(t)*8,
                        x+1.1f,-23+(float)Math.cos(t+.45)*8,z+(float)Math.sin(t+.45)*8);
                }
            }
        }
        disc(true,NIGHT,NIGHT,2,1,-78,16,12);
        disc(true,BLUE,GLASS,2,1,-78.3f,14.8f,1);
        disc(true,DARK,DARK,2,1,-78.7f,13.3f,1);
        face(DEEP,-10,2,-79, -3,12,-79,8,11,-79,-9,-3,-79);
        rear(ICE,-3,0,10,1,-79.5f);
    }

    void render(double roll,double pitch) {
        if (roll==lastRoll && pitch==lastPitch) return;
        lastRoll=roll; lastPitch=pitch; revision++;
        Arrays.fill(pixels,0);
        Arrays.fill(depth,Float.NEGATIVE_INFINITY);
        pose.set(roll,pitch);
        for(int i=0;i<4;i++) pose.project(i%2==0?-35:35,-23,i<2?46:-46,hub[i]);
        for(int i=0;i<faces.size();i++) {
            float[] f=faces.get(i);
            pose.project(f[0],f[1],f[2],a);
            pose.project(f[3],f[4],f[5],b);
            for(int j=6;j<f.length;j+=3) {
                pose.project(f[j],f[j+1],f[j+2],c);
                triangle(shades.get(i));
                System.arraycopy(c,0,b,0,3);
            }
        }
    }
    private void triangle(int color) {
        float bx=b[0]-a[0], by=b[1]-a[1], cx=c[0]-a[0], cy=c[1]-a[1];
        float det=bx*cy-by*cx;
        if(Math.abs(det)<.0001f) return;
        int left=Math.max(-MID,(int)Math.ceil(Math.min(a[0],Math.min(b[0],c[0]))));
        int right=Math.min(MID-1,(int)Math.floor(Math.max(a[0],Math.max(b[0],c[0]))));
        int top=Math.max(-MID,(int)Math.ceil(Math.min(a[1],Math.min(b[1],c[1]))));
        int bottom=Math.min(MID-1,(int)Math.floor(Math.max(a[1],Math.max(b[1],c[1]))));
        for(int y=top;y<=bottom;y++) for(int x=left;x<=right;x++) {
            float u=((x-a[0])*cy-(y-a[1])*cx)/det;
            float v=((y-a[1])*bx-(x-a[0])*by)/det;
            if(u<-.00001f || v<-.00001f || u+v>1.00001f) continue;
            float z=a[2]+u*(b[2]-a[2])+v*(c[2]-a[2]);
            int k=(y+MID)*SIZE+x+MID;
            if(z>=depth[k]) {depth[k]=z;pixels[k]=color;}
        }
    }
}
