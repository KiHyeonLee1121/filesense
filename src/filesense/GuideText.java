package filesense;

import javax.swing.*;
import javax.swing.text.*;
import java.awt.Insets;
import static filesense.Style.*;
import static filesense.Messages.text;

final class GuideText extends JTextPane {
    private static final long serialVersionUID = 1L;
    GuideText() {
        setEditable(false);
        setFont(font(14,false));
        setMargin(new Insets(6,2,4,6));
        setBackground(WHITE);
        getAccessibleContext().setAccessibleName(text("ui.guide"));
    }
    void display(String message, boolean warning) {
        String value = message.replace("\n\n","\n");
        setText(value);
        StyledDocument document = getStyledDocument();
        var spacing = new SimpleAttributeSet();
        StyleConstants.setSpaceBelow(spacing,3);
        document.setParagraphAttributes(0,value.length(),spacing,false);
        int pos = 0;
        for (String line : value.split("\n")) {
            boolean first = pos == 0;
            var style = new SimpleAttributeSet();
            StyleConstants.setForeground(style,first ? (warning ? RED : INK) : MUTED);
            StyleConstants.setBold(style,first);
            StyleConstants.setFontSize(style,first ? 15 : 13);
            document.setCharacterAttributes(pos,line.length(),style,true);
            if (line.startsWith(text("guide.loss"))) {
                StyleConstants.setForeground(style,INK);
                StyleConstants.setBold(style,true);
                document.setCharacterAttributes(pos,text("guide.loss").length(),style,true);
            }
            pos += line.length()+1;
        }
        setCaretPosition(0);
    }
}
