package dev.eloadoa.hub.common;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static dev.eloadoa.hub.common.HubRules.*;

/** Small server-local cosmetic/visibility preferences; no gameplay data. Atomic replacement. */
public final class Preferences {
    private static final int MAX=100_000;
    private final Path file;
    private Map<UUID,Preference> values;
    public Preferences(Path file)throws IOException{
        this.file=file;Map<UUID,Preference> loaded=new HashMap<>();
        if(Files.exists(file)){
            if(Files.size(file)>16_000_000)throw new IOException("Preferences exceed limit");
            Properties p=new Properties();
            try(InputStream in=Files.newInputStream(file)){p.load(in);}
            if(!"1".equals(p.getProperty("schema")))throw new IOException("Invalid preferences schema");
            try{
                for(String key:p.stringPropertyNames()){
                    if(key.equals("schema"))continue;
                    UUID id=UUID.fromString(key);String[] parts=p.getProperty(key).split(",",-1);
                    if(parts.length!=2||!Set.of("true","false").contains(parts[0]))throw new IllegalArgumentException("Invalid preference");
                    if(loaded.put(id,new Preference(Boolean.parseBoolean(parts[0]),Cosmetic.valueOf(parts[1])))!=null||loaded.size()>MAX)throw new IllegalArgumentException("Duplicate or excessive preferences");
                }
            }catch(IllegalArgumentException e){throw new IOException("Invalid preferences",e);}
        }
        values=Map.copyOf(loaded);
    }
    public Preference get(UUID id){return values.getOrDefault(id,Preference.defaults());}
    public void put(UUID id,Preference value)throws IOException{
        Objects.requireNonNull(id);Objects.requireNonNull(value);
        if(get(id).equals(value))return;
        Map<UUID,Preference> candidate=new HashMap<>(values);
        if(value.equals(Preference.defaults()))candidate.remove(id);else candidate.put(id,value);
        if(candidate.size()>MAX)throw new IOException("Preference capacity reached");
        Properties p=new Properties();p.setProperty("schema","1");
        candidate.forEach((key,v)->p.setProperty(key.toString(),v.hidePlayers()+","+v.cosmetic().name()));
        Path parent=file.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path tmp=Files.createTempFile(parent,"hub-preferences-",".tmp");
        try{
            try(FileOutputStream out=new FileOutputStream(tmp.toFile())){p.store(out,"EloadoaHub preferences");out.getFD().sync();}
            try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
            values=Map.copyOf(candidate);
        }finally{Files.deleteIfExists(tmp);}
    }
}
