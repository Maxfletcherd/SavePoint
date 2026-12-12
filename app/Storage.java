package uk.savepoint.local;

import android.os.Build;
import android.os.Environment;
import java.io.*;

final class Storage {
    static File defaults() {
        return new File(Environment.getExternalStorageDirectory(),
                "Android/data/dev.nxnative.android.peanuts/files/saves");
    }
    static boolean allowed() {
        return Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager();
    }
    // Probe a descriptor without reading any bytes, acquiring a lock or requesting write access.
    static boolean readable(File f,int depth) {
        if(depth>10 || java.nio.file.Files.isSymbolicLink(f.toPath())) return false;
        if(f.isFile()) {
            try(FileInputStream in=new FileInputStream(f)){return in.getFD().valid();}
            catch(IOException e){return false;}
        }
        File[] children=f.listFiles();
        if(children!=null) for(File child:children)if(readable(child,depth+1))return true;
        return false;
    }
    static String report() {
        File[] entries=defaults().listFiles();
        int folders=0, open=0, locks=0;
        if(entries!=null) for(File f:entries) {
            if(f.getName().matches("[a-fA-F0-9]{16}") && f.isDirectory()){
                folders++;
                if(readable(f,0))open++;
            } else if(f.getName().endsWith(".lock") && readable(f,0))locks++;
        }
        return "Peanuts default folder · " + (entries==null?"restricted":folders+" games / "+open+" readable / "+locks+" readable locks") +
            "\nShared folder access · " + (allowed() ? "granted" : "off");
    }
}
