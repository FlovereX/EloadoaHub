package dev.eloadoa.hub.paper;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Starts the real plugin with good, old and broken config files. A mistake must never cost the admin their settings. */
public final class PluginTest {
    private static int checks;
    private static void yes(boolean ok,String what){checks++;if(!ok)throw new AssertionError(what);}
    private static FakePaper boot(Path folder,byte[] config)throws Exception{
        Files.createDirectories(folder);if(config!=null)Files.write(folder.resolve("config.yml"),config);
        return new FakePaper(folder).enable();
    }
    private static byte[] file(Path folder)throws Exception{return Files.readAllBytes(folder.resolve("config.yml"));}
    private static boolean logged(FakePaper p,String start,String text){return p.log.stream().anyMatch(l->l.startsWith(start)&&l.contains(text));}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("hub-plugin");var utf=StandardCharsets.UTF_8;
        String custom="# my notes\nhub-world: custom_hub\nhotbar:\n  enabled: false\ncommands:\n  eloadoa: \"rtp world custom\"\nprotection:\n  void-y: 40\n  rescue-spawn:\n    x: 1.5\n    y: 70.0\n    z: 2.5\n";
        Map<String,byte[]> broken=new LinkedHashMap<>();
        broken.put("tab",(custom+"\tcosmetics: true\n").getBytes(utf));
        broken.put("quote",(custom+"extra: \"open\n").getBytes(utf));
        broken.put("text instead of a section",custom.replace("hotbar:\n  enabled: false","hotbar: off please").getBytes(utf));
        broken.put("not UTF-8",(custom+"# caf\u00e9\n").getBytes(StandardCharsets.ISO_8859_1));
        for(var bad:broken.entrySet()){
            Path folder=root.resolve(bad.getKey().replace(' ','-'));FakePaper p=boot(folder,bad.getValue());
            yes(Arrays.equals(bad.getValue(),file(folder)),"broken config kept byte for byte: "+bad.getKey());
            yes(logged(p,"SEVERE","config.yml"),"broken config is logged: "+bad.getKey());
            yes(p.plugin.isEnabled()&&p.enableFailure==null,"hub stays protected with built-in settings: "+bad.getKey());
            yes(logged(p,"INFO","in world 'hub'"),"built-in settings are used: "+bad.getKey());
            var staff=p.join("Staff");p.run(staff,"ehub setspawn");
            yes(staff.saw("config.yml"),"staff are told why the spawn cannot be saved: "+bad.getKey());
            yes(Arrays.equals(bad.getValue(),file(folder)),"setspawn does not replace a broken config: "+bad.getKey());
            p.disable();yes(Arrays.equals(bad.getValue(),file(folder)),"stopping does not replace a broken config: "+bad.getKey());
        }
        Path fresh=root.resolve("fresh");FakePaper p=boot(fresh,null);
        yes(p.plugin.isEnabled()&&new String(file(fresh),utf).contains("hub-world: hub"),"first start writes the default file");
        byte[] complete=new String(file(fresh),utf).replace("hub-world: hub","hub-world:   lobby # ours").getBytes(utf);
        Path same=root.resolve("complete");p=boot(same,complete);
        yes(logged(p,"INFO","in world 'lobby'")&&Arrays.equals(complete,file(same)),"a complete config is never rewritten");
        Path old=root.resolve("older");p=boot(old,custom.getBytes(utf));String upgraded=new String(file(old),utf);
        yes(logged(p,"INFO","in world 'custom_hub'"),"custom settings are used");
        yes(upgraded.contains("# my notes")&&upgraded.contains("rtp world custom")&&upgraded.contains("void-y: 40")&&upgraded.contains("x: 1.5")&&upgraded.contains("profile"),"an older config keeps its settings and gains new ones");
        yes(!logged(p,"SEVERE",""),"a good config logs no error");
        // What 0.1.0 wrote must load, and what this build leaves behind must load in 0.1.0.
        Path mixed=root.resolve("mixed");Files.createDirectories(mixed);Files.write(mixed.resolve("config.yml"),custom.getBytes(utf));
        FakePaper before=new FakePaper(mixed).enable(FakePaper.released("EloadoaHub-Paper-0.1.0.jar"));yes(before.plugin.isEnabled(),"0.1.0 starts");before.disable();byte[] written=file(mixed);
        p=new FakePaper(mixed).enable();yes(logged(p,"INFO","in world 'custom_hub'")&&Arrays.equals(written,file(mixed)),"config from 0.1.0 needs no rewrite");p.disable();
        before=new FakePaper(mixed).enable(FakePaper.released("EloadoaHub-Paper-0.1.0.jar"));yes(before.plugin.isEnabled()&&logged(before,"INFO","in world 'custom_hub'"),"rolling back to 0.1.0 works");
        System.out.println("PASS: "+checks+" hub plugin config checks.");
    }
}
