package kr.ac.jbnu.se.tetris.ui;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import kr.ac.jbnu.se.tetris.ai.AiCatalog;
import kr.ac.jbnu.se.tetris.settings.SaveData;

/** Reproducible headless screenshots of the added rules. */
public final class PartyPreviewTool {
    public static void main(String[] args) throws Exception {
        kr.ac.jbnu.se.tetris.TestSandbox.apply();
        Path out=Path.of("build/party-preview");Files.createDirectories(out);
        try(AiCatalog catalog=AiCatalog.load(Path.of("models"))) {
            GameSession session=PartyIntegrationTest.session(catalog,true);
            try {
                GamePanel panel=PartyIntegrationTest.panel(session);
                shot(panel,1280,720,out.resolve("normal.png"));
                while(session.match.time()<28000)session.match.tick(null,null);
                shot(panel,960,540,out.resolve("sudden-warning.png"));
                while(session.match.time()<30000)session.match.tick(null,null);
                session.requestParty();session.advance(null);
                shot(panel,1280,720,out.resolve("attack-ready.png"));
                shot(panel,960,540,out.resolve("attack-ready-small.png"));
                HelpPanel help=new HelpPanel(() -> kr.ac.jbnu.se.tetris.settings.UserSettings.defaults(),() -> {});
                shot(help,1280,720,out.resolve("help.png"));
                SettingsPanel settings=new SettingsPanel(SaveData.inMemory(),() -> {}, u -> {});
                shot(settings,1280,720,out.resolve("settings-keys.png"));
            } finally {session.stop();}
        }
        System.exit(0);
    }
    private static void shot(javax.swing.JComponent panel,int w,int h,Path path)throws Exception {
        panel.setSize(w,h);
        BufferedImage image=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=image.createGraphics();
        try {panel.printAll(g);} finally {g.dispose();}
        ImageIO.write(image,"png",path.toFile());
    }
}
