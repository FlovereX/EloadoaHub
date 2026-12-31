package dev.eloadoa.hub.paper;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermission;
import java.util.*;

/**
 * Checks config.yml before the plugin uses it. Bukkit loads an unreadable file as empty, and saving
 * afterwards replaces every custom setting with defaults. Here a bad file is reported and left alone.
 */
final class SafeConfig {
    /** Settings are the parsed file, or only the built-in defaults when a problem was found. */
    record Loaded(YamlConfiguration settings,String problem){boolean valid(){return problem==null;}}
    private SafeConfig(){}
    static Loaded load(JavaPlugin plugin){
        YamlConfiguration defaults=new YamlConfiguration();
        try(InputStream in=Objects.requireNonNull(plugin.getResource("config.yml"),"built-in config.yml")){
            defaults.loadFromString(new String(in.readAllBytes(),StandardCharsets.UTF_8));
        }catch(IOException|InvalidConfigurationException e){throw new IllegalStateException("Built-in config.yml is unusable",e);}
        plugin.saveDefaultConfig();
        Path file=plugin.getDataFolder().toPath().resolve("config.yml");
        YamlConfiguration own=new YamlConfiguration();
        try{own.loadFromString(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(Files.readAllBytes(file))).toString());}
        catch(CharacterCodingException e){return new Loaded(defaults,"the file is not UTF-8 text");}
        catch(IOException e){return new Loaded(defaults,"the file cannot be read ("+e+")");}
        catch(InvalidConfigurationException|RuntimeException e){return new Loaded(defaults,String.valueOf(e.getMessage()).strip().replaceAll("\\s+"," "));}
        boolean missing=false;
        for(String key:defaults.getKeys(true)){
            boolean section=defaults.isConfigurationSection(key);
            if(!own.isSet(key)){missing|=!section;continue;}
            // Filling in defaults here would erase what the admin wrote.
            if(section!=own.isConfigurationSection(key))return new Loaded(defaults,"'"+key+"' must "+(section?"contain indented settings":"be a single value"));
            Object expected=defaults.get(key),actual=own.get(key);
            String kind=expected instanceof Number?"a number":expected instanceof Boolean?"true or false":expected instanceof List?"a list":null;
            boolean fits=expected instanceof Number?actual instanceof Number:expected instanceof Boolean?actual instanceof Boolean:!(expected instanceof List)||actual instanceof List;
            if(!section&&!fits)plugin.getLogger().warning("config.yml: '"+key+"' should be "+kind+"; its value is ignored.");
        }
        own.setDefaults(defaults);
        if(missing){
            own.options().copyDefaults(true);
            try{replace(file,own.saveToString());}
            catch(IOException e){plugin.getLogger().warning("New settings could not be added to config.yml; built-in values are used for them ("+e+").");}
        }
        return new Loaded(own,null);
    }
    /** Complete file or no change, even if the server stops midway. Keeps links and permissions. */
    static void replace(Path file,String text)throws IOException{
        Path target=file.toRealPath(),temp=Files.createTempFile(target.getParent(),"config-",".tmp");
        try{
            try{Set<PosixFilePermission> mode=Files.getPosixFilePermissions(target);Files.setPosixFilePermissions(temp,mode);}
            catch(UnsupportedOperationException ignored){/* not a POSIX file system */}
            try(FileChannel out=FileChannel.open(temp,StandardOpenOption.WRITE)){
                ByteBuffer data=ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8));
                while(data.hasRemaining())out.write(data);
                out.force(true);
            }
            Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(temp);}
    }
}
