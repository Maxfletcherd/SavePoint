package uk.savepoint.local;

import android.content.*;
import android.net.Uri;
import android.database.Cursor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import static uk.savepoint.local.Snapshot.*;

/** Only a persistently granted local per-game folder. Never write to another emulator's live tree. */
final class SaveFolder implements Vault.Folder {
    final ContentResolver resolver;
    final Uri tree;
    SaveFolder(Context c,String uri){resolver=c.getContentResolver();tree=Uri.parse(uri);}
    public Snapshot read()throws IOException{
        try{
            require("com.android.externalstorage.documents".equals(tree.getAuthority()),"Pick a folder in local storage");
            String root=DocumentsContract.getTreeDocumentId(tree);
            require(root.contains("/")&&!root.toLowerCase(java.util.Locale.ROOT).contains(":android/"),"Pick one game folder outside Android");
            Snapshot s=new Snapshot();walk(s,root,"main/",0,new int[1]);s.hash();return s;
        }catch(RuntimeException e){throw new IOException("Re-select the game save folder",e);}
    }
    void walk(Snapshot s,String id,String prefix,int depth,int[] count)throws IOException{
        require(depth<24,"Too many folders");
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
        try(Cursor cur=resolver.query(children,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE,Document.COLUMN_LAST_MODIFIED,Document.COLUMN_SIZE},null,null,null)){
            require(cur!=null,"Folder unavailable");
            while(cur.moveToNext()){
                require(++count[0]<=2048,"Choose one game only");
                String name=cur.getString(1),child=cur.getString(0);
                require(name!=null&&!name.contains("/"),"Bad file name");
                String path=prefix+name;Snapshot.name(path);
                if(Document.MIME_TYPE_DIR.equals(cur.getString(2)))walk(s,child,path+"/",depth+1,count);
                else{
                    try(InputStream in=resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree,child))){
                        require(in!=null,"Unavailable file");s.add(path,in);
                    }
                    require(cur.isNull(4)||s.files.get(path).length==cur.getLong(4),"Save still changing");
                    s.modified=Math.max(s.modified,cur.getLong(3));
                }
            }
            require(!cur.getExtras().getBoolean(DocumentsContract.EXTRA_LOADING,false),"Folder loading");
        }
    }
}
