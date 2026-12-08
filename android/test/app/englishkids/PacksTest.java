package app.englishkids;
import java.io.*; import java.util.zip.*;
public class PacksTest {
  public static void main(String[] a) throws Exception {
    if (!Packs.norm("Попробуй ещё раз!").equals("попробуй еще раз") || !Packs.norm("The cat’s here.").equals("the cat's here")) throw new Error("norm");
    System.out.println("en=" + Packs.loadAll(new FileInputStream(a[0])).size() + " ru=" + Packs.loadAll(new FileInputStream(a[1])).size());
    File f = File.createTempFile("pack", ".zip");
    try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) { for (String n : new String[]{"Cat.mp3", "кошка.wav", "x.txt"}) { z.putNextEntry(new ZipEntry(n)); z.write(1); } }
    System.out.println(Packs.byNames(new ZipFile(f)));
  }
}
