import com.eventmaster.client.ClientWindow;
import com.eventmaster.client.net.ClientConfig;
import javafx.application.Platform;
import javafx.stage.Stage;

import java.util.List;

/** Controle du mode visiteur : ouvre le catalogue sans compte et verifie que les evenements s'affichent.
 *  Usage (serveur demarre) : java -cp client/target/eventmaster-client.jar scripts/GuestCheck.java */
public class GuestCheck {
    public static void main(String[] args) throws Exception {
        Platform.startup(() -> { });
        Platform.runLater(() -> {
            Stage stage = new Stage();
            stage.setWidth(1000);
            stage.setHeight(650);
            ClientWindow w = new ClientWindow(stage, ClientConfig.parse(List.of()));
            w.showMain();          // sans connexion : mode visiteur
        });
        Thread.sleep(4000);
        Platform.runLater(() -> {
            var w = javafx.stage.Window.getWindows().stream().filter(x -> x instanceof Stage).map(x -> (Stage) x).findFirst().orElseThrow();
            var tabs = ((javafx.scene.control.TabPane) ((javafx.scene.layout.StackPane) ((javafx.scene.layout.BorderPane) w.getScene().getRoot()).getCenter()).getChildren().get(0)).getTabs();
            var split = (javafx.scene.control.SplitPane) tabs.get(0).getContent();
            var table = (javafx.scene.control.TableView<?>) ((javafx.scene.layout.VBox) split.getItems().get(0)).getChildren().get(1);
            System.out.println("Mode visiteur : " + tabs.size() + " onglet(s), " + table.getItems().size() + " evenement(s) affiche(s) sans connexion");
        });
        Thread.sleep(500);
        Platform.exit();
    }
}
