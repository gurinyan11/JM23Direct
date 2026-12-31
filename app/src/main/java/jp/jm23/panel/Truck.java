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
    Truck() {
        // Chassis, rocker, shoulder, bonnet.
        box(GLASS,DARK,GLASS,-26,26,-26,-11,-61,62);
        box(DEEP,ICE,BLUE,-31,31,-17,8,-66,66);
        box(SEA,LIGHT,CYAN,-31,31,0,8,-66,64);
        box(BLUE,ICE,ICE,-30,30,8,10,31,64);
        face(DARK,31,-12,-66,31,-12,66,31,-9,66,31,-9,-66);
        box(DARK,SEA,DEEP,-32,32,-20,-14,-68,66);
        box(GLASS,GLASS,NIGHT,-29,29,-24,-20,-58,57);
        box(GLASS,BLUE,DARK,-33,33,-19,-15,-70,-64);
        // Greenhouse with a slightly narrower roof and inset glass.
        face(CYAN,-31,8,-66,31,8,-66,28,36,-62,-28,36,-62);
        face(SEA,31,8,-66,31,8,34,28,36,13,28,36,-62);
        face(BLUE,-31,8,34,31,8,34,28,36,13,-28,36,13);
        box(CYAN,LIGHT,ICE,-28,28,35,38,-62,14);
        for(int x=-21;x<26;x+=10)
            face(ICE,x,38.1f,-56,x+2,38.1f,-56,x+2,38.1f,10,x,38.1f,10);
        face(NIGHT,-27,10,-66.2f,27,10,-66.2f,25,33,-63,-25,33,-63);
        face(GLASS,-25,12,-66.6f,25,12,-66.6f,23,31,-63.6f,-23,31,-63.6f);
        face(DARK,-24,14,-67, -24,20,-66, -10,31,-64, -4,31,-64);
        face(DEEP,-24,23,-66,-24,26,-65.5f,-17,31,-64,-14,31,-64);
        face(DARK,4,12,-67,12,12,-67,23,22,-65.4f,23,29,-64.4f);
        rear(ICE,-10,33,20,1.7f,-63.8f);
        face(NIGHT,31.4f,10,-60,31.4f,10,-24,28.9f,33,-24,28.9f,33,-59);
        face(NIGHT,31.4f,10,-20,31.4f,10,29,28.9f,33,10,28.9f,33,-20);
        face(DARK,31.6f,12,-55,31.6f,12,-48,29.4f,31,-29,29.4f,31,-36);
        face(DARK,31.6f,12,-13,31.6f,12,-4,29.4f,31,9,29.4f,31,0);
        box(DARK,ICE,CYAN,30,38,9,15,22,26);
        face(GLASS,31.6f,2,-18,31.6f,2,-10,31.6f,4,-10,31.6f,4,-18);
        for(int z:new int[]{-22,29}) face(DEEP,31.2f,-13,z,31.2f,8,z,31.2f,8,z+1,31.2f,-13,z+1);
        for(int x:new int[]{-31,24}) {
            rear(GLASS,x,-12,7,19,-66.3f);
            rear(CYAN,x+1,-11,5,7,-66.6f);
            rear(LIGHT,x+1,-3,5,3,-66.6f);
            rear(CYAN,x+1,1,5,5,-66.6f);
        }
        rear(GLASS,-21,1,8,3,-66.4f);
        rear(ICE,-8,-19,16,5,-70.4f);
        for(int z:new int[]{46,-46}) {
            // Squared-off fender flare and both wheels.
            for(int i=0;i<12;i++) {
                double t=i*Math.PI/12, n=(i+1)*Math.PI/12;
                float u=(float)Math.cos(t),v=(float)Math.sin(t);
                float s=(float)Math.cos(n),w=(float)Math.sin(n);
                face(DARK,36,-23+16*v,z+16*u,36,-23+16*w,z+16*s,36,-23+19*w,z+19*s,36,-23+19*v,z+19*u);
                face(BLUE,31,-23+19*v,z+19*u,31,-23+19*w,z+19*s,36,-23+19*w,z+19*s,36,-23+19*v,z+19*u);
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
        disc(true,NIGHT,NIGHT,2,1,-78,15,12);
        disc(true,BLUE,GLASS,2,1,-78.3f,13.6f,1);
        disc(true,DARK,DARK,2,1,-78.7f,12.5f,1);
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
