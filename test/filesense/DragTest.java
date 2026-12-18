package filesense;

import java.awt.*;
import java.awt.event.*;
import java.util.List;
import java.util.ArrayList;
import javax.swing.*;
import static filesense.Domain.*;
import static filesense.CoreTest.check;
import static java.awt.event.MouseEvent.*;

public class DragTest {
    static void send(JTable table,int type,int x,int y) {
        table.dispatchEvent(new MouseEvent(table,type,System.currentTimeMillis(),
            type==MOUSE_RELEASED?0:BUTTON1_DOWN_MASK,x,y,x,y,1,false,type==MOUSE_DRAGGED?0:1));
    }
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Style.install();
            JFrame frame = new JFrame();
            try {
                FileTableModel rows = new FileTableModel();
                rows.setItems(List.of(new FileItem("a.txt","a.txt",false,1,0,Entry.empty()),
                    new FileItem("b.txt","b.txt",false,2,0,Entry.empty())));
                var received = new ArrayList<List<String>>();
                var zone = new DropZonePanel(Category.NEEDED,Style.GREEN,new Object(),received::add,()->{});
                var table = new FileDragTable(rows,frame,()->List.of(zone));
                frame.setLayout(new GridLayout(1,2));
                frame.add(table);
                frame.add(zone);
                frame.setSize(840,360);
                frame.addNotify();
                frame.validate();
                table.setRowSelectionInterval(0,1);
                Point p = SwingUtilities.convertPoint(zone,80,zone.getHeight()-30,table);
                for (int i=0;i<3;i++) {
                    send(table,MOUSE_PRESSED,4,6);
                    send(table,MOUSE_DRAGGED,p.x,p.y);
                    check(frame.getGlassPane().isVisible(),"drag preview");
                    if (i==0) table.getActionMap().get("cancelDrag").actionPerformed(null);
                    send(table,MOUSE_RELEASED,i==1?-5:p.x,p.y);
                    check(!frame.getGlassPane().isVisible(),"preview cleared");
                    check(received.size()==(i==2?1:0),"cancel or single drop");
                }
                check(received.get(0).equals(List.of("a.txt","b.txt")),"multi selection preserved");
            } finally { frame.dispose(); }
        });
        System.out.println("DragTest PASS floating preview, ESC, outside, multi-file drop over child");
    }
}
