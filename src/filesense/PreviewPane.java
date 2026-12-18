package filesense;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.swing.*;
import javax.xml.stream.*;
import static filesense.Messages.text;
import static filesense.Style.*;

// Preview is opt-in per tab. Never launch a viewer, extract a file or render HTML.
final class PreviewPane extends JPanel {
    record Preview(String body, BufferedImage image) {}
    private final JLabel status = label("",12,false,MUTED);
    private final JTextArea content = new JTextArea();
    private BufferedImage thumbnail;
    private final JPanel image = new JPanel() {
        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (thumbnail==null || getWidth()<=0 || getHeight()<=0) return;
            double factor=Math.min(1,Math.min(getWidth()/(double)thumbnail.getWidth(),getHeight()/(double)thumbnail.getHeight()));
            int w=Math.max(1,(int)(thumbnail.getWidth()*factor)),h=Math.max(1,(int)(thumbnail.getHeight()*factor));
            var g=smooth(graphics);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(thumbnail,(getWidth()-w)/2,(getHeight()-h)/2,w,h,null);
            g.dispose();
        }
    };
    private final JScrollPane area = scroll(content);
    private final PathPolicy policy;
    private Domain.FileItem selected;
    private SwingWorker<Preview,Void> task;
    private boolean active;
    PreviewPane(PathPolicy policy) {
        super(new BorderLayout(0,6));
        this.policy=policy;
        setBorder(BorderFactory.createEmptyBorder(6,2,0,2));
        content.setEditable(false);
        content.setLineWrap(true);
        content.setFont(font(14,false));
        add(status,BorderLayout.NORTH);
        add(area);
        select(null);
    }
    void active(boolean enabled) {
        active=enabled;
        if (enabled) load();
    }
    void select(Domain.FileItem item) {
        if (task!=null) task.cancel(true);
        task=null;
        selected=item;
        content.setText("");
        thumbnail=null;
        area.setViewportView(content);
        status.setText(text(item==null?"preview.select":"preview.wait"));
        load();
    }
    private void load() {
        if (!active || selected==null || task!=null) return;
        var request=selected;
        task=new SwingWorker<>() {
            @Override protected Preview doInBackground() throws Exception { return read(policy,request); }
            @Override protected void done() {
                if (this!=task || isCancelled()) return;
                try {
                    Preview data=get();
                    if (data.image()!=null) {
                        thumbnail=data.image();
                        area.setViewportView(image);
                    } else {
                        content.setText(data.body());
                        content.setCaretPosition(0);
                    }
                    status.setText(text("preview.info",request.name()));
                } catch(Exception ex) { status.setText(text("preview.none")); }
            }
        };
        task.execute();
    }
    static Preview read(PathPolicy policy,Domain.FileItem file) throws Exception {
        var before=Fingerprint.attributes(policy,file.path());
        if (before.size()!=file.size() || java.time.Instant.parse(before.modified()).toEpochMilli()!=file.modified()) throw new Failure("CHANGED");
        var type=FormatCheck.inspect(policy,file.path());
        if (type.conflict() || type.status()==FormatCheck.Status.EMPTY) throw new IOException();
        String ext=Dictionary.extension(file.name());
        Preview result;
        try(var stream=Files.newInputStream(policy.resolve(file.path()),LinkOption.NOFOLLOW_LINKS)) {
            if (Set.of("jpg","jpeg","png","bmp","gif").contains(ext) && before.size()<=24L*1024*1024) {
                result=new Preview("",image(stream));
            } else if ("ZIP".equals(type.kind()) && Set.of("zip","jar","docx","hwpx","pptx","odt").contains(ext)) {
                result=new Preview(archive(stream,ext),null);
            } else if ("UTF8".equals(type.kind()) || Set.of("txt","csv","tsv","md","log","ini","json","xml","cfg","yaml","java","py","js","css","html","sql","yml","toml","properties").contains(ext)) {
                byte[] bytes=stream.readNBytes(16384);
                Charset cs=bytes.length>=2 && ((bytes[0]==-1 && bytes[1]==-2)||(bytes[0]==-2 && bytes[1]==-1)) ?
                    StandardCharsets.UTF_16 : StandardCharsets.UTF_8;
                String value=new String(bytes,cs);
                if (value.indexOf('\0')>=0 || value.chars().filter(c->c==0xfffd).limit(3).count()>2) throw new IOException();
                result=new Preview(value,null);
            } else throw new IOException();
        }
        if (!before.equals(Fingerprint.attributes(policy,file.path()))) throw new Failure("CHANGED");
        return result;
    }
    private static BufferedImage image(InputStream in) throws Exception {
        try(var input=new MemoryCacheImageInputStream(in)) {
            var readers=ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException();
            var reader=readers.next();
            try {
                reader.setInput(input,true,true);
                int w=reader.getWidth(0),h=reader.getHeight(0);
                if (w<=0 || h<=0 || (long)w*h>48000000 || Math.max(w,h)>32000) throw new IOException();
                var param=reader.getDefaultReadParam();
                int factor=Math.max(1,Math.max(w/1000,h/500));
                param.setSourceSubsampling(factor,factor,0,0);
                BufferedImage source=reader.read(0,param);
                double scale=Math.min(1,Math.min(760d/source.getWidth(),300d/source.getHeight()));
                var scaled=new BufferedImage(Math.max(1,(int)(source.getWidth()*scale)),Math.max(1,(int)(source.getHeight()*scale)),BufferedImage.TYPE_INT_ARGB);
                Graphics2D g=scaled.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(source,0,0,scaled.getWidth(),scaled.getHeight(),null);
                g.dispose();
                return scaled;
            } finally { reader.dispose(); }
        }
    }
    private static String archive(InputStream stream,String ext) throws Exception {
        String expected=switch(ext) {
            case "docx" -> "word/document.xml";
            case "pptx" -> "ppt/slides/slide1.xml";
            case "hwpx" -> "Contents/section0.xml";
            case "odt" -> "content.xml";
            default -> "";
        };
        StringBuilder out=new StringBuilder();
        try(var zip=new ZipInputStream(stream)) {
            int budget=2*1024*1024;
            byte[] chunk=new byte[8192];
            for (int i=0; i<80 && budget>0 && out.length()<8192;i++) {
                ZipEntry entry=zip.getNextEntry();
                if (entry==null) break;
                if (entry.getName().equals(expected) && !expected.isEmpty())
                    return xml(zip.readNBytes(Math.min(512*1024,budget)));
                if (expected.isEmpty()) out.append(entry.getName(),0,Math.min(200,entry.getName().length())).append('\n');
                while (budget>0) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    int n=zip.read(chunk,0,Math.min(chunk.length,budget));
                    if (n<0) break;
                    budget-=n;
                }
            }
        }
        if (out.length()==0) throw new IOException();
        return out.toString();
    }
    private static String xml(byte[] bytes) throws Exception {
        var factory=XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD,false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES,false);
        factory.setXMLResolver((a,b,c,d)->{ throw new XMLStreamException(); });
        var reader=factory.createXMLStreamReader(new ByteArrayInputStream(bytes));
        StringBuilder body=new StringBuilder();
        try {
            while (reader.hasNext() && body.length()<12000) {
                int event=reader.next();
                if (event==XMLStreamConstants.DTD || event==XMLStreamConstants.ENTITY_REFERENCE) throw new IOException();
                if (reader.isCharacters() && !reader.isWhiteSpace()) body.append(reader.getText());
                if (reader.isEndElement() && reader.getLocalName().equals("p")) body.append('\n');
            }
        } finally { reader.close(); }
        if (body.toString().isBlank()) throw new IOException();
        return body.substring(0,Math.min(12000,body.length()));
    }
}
