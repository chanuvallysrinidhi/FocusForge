package com.focusforge;
import javafx.application.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.stage.*;
import java.nio.file.*;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;

/** Headless JavaFX smoke test, using Monocle only in the test environment. */
public class UiSmokeTest {
    static void button(Stage stage,String text){
        stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
        Button b=(Button)stage.getScene().getRoot().lookupAll(".button").stream().filter(n->n instanceof Button && ((Button)n).getText().equals(text)).findFirst().orElseThrow(()->new AssertionError("Missing button: "+text));b.fire();
    }
    static DialogPane dialog(Stage main){
        return Window.getWindows().stream().filter(w->w!=main && w.isShowing()).map(w->w.getScene().getRoot()).filter(n->n instanceof DialogPane).map(n->(DialogPane)n).findFirst().orElseThrow();
    }
    public static void main(String[] args)throws Exception{
        if(System.getenv("FF_DB_URL")!=null && !System.getenv("FF_DB_URL").isBlank())throw new IllegalArgumentException("Unset FF_DB_URL before running local-only tests.");
        Path home=Files.createTempDirectory("ff-ui-");System.setProperty("user.home",home.toString());
        try(Store s=new Store(home.resolve(".focusforge-v1"))){s.register("student","password123".toCharArray());}
        CountDownLatch done=new CountDownLatch(1);Throwable[] failure=new Throwable[1];
        Platform.startup(()->{
            try{
                Stage stage=new Stage();new FocusForgeApp().start(stage);stage.getScene().getRoot().applyCss();
                for(Node n:stage.getScene().getRoot().lookupAll(".text-field")){
                    if(n instanceof PasswordField p)p.setText("password123");else if(n instanceof TextField t)t.setText("student");
                }
                button(stage,"Sign in");stage.getScene().getRoot().applyCss();button(stage,"Load sample workspace");
                Platform.runLater(()->{
                    DialogPane pane=dialog(stage);ScrollPane scroll=(ScrollPane)pane.getContent();javafx.scene.layout.VBox fields=(javafx.scene.layout.VBox)scroll.getContent();
                    ((TextField)fields.getChildren().get(1)).setText("Finish Java project");
                    ((TextField)fields.getChildren().get(3)).setText("Build something useful");
                    for(Node node:fields.getChildren())if(node instanceof TextArea area)area.setText("Design screens | 45\nWrite Java services | 90");
                    ((Button)pane.lookupButton(ButtonType.OK)).fire();
                });
                button(stage,"+ New goal");
                button(stage,"Goals");stage.getScene().getRoot().applyCss();
                Platform.runLater(()->{
                    DialogPane pane=dialog(stage);ScrollPane scroll=(ScrollPane)pane.getContent();javafx.scene.layout.VBox fields=(javafx.scene.layout.VBox)scroll.getContent();
                    for(Node node:fields.getChildren())if(node instanceof CheckBox check)check.setSelected(true);
                    ((Button)pane.lookupButton(ButtonType.OK)).fire();
                });
                button(stage,"Log time");
                for(String tab:new String[]{"Goals","Today & Calendar","Focus room","Insights","Check-in","Screen time","Reminders","Settings","Overview"}){
                    button(stage,tab);stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
                    if(tab.equals("Overview") || tab.equals("Goals") || tab.equals("Insights")){
                        WritableImage image=stage.getScene().snapshot(null);BufferedImage png=new BufferedImage((int)image.getWidth(),(int)image.getHeight(),BufferedImage.TYPE_INT_ARGB);
                        for(int y=0;y<png.getHeight();y++)for(int x=0;x<png.getWidth();x++)png.setRGB(x,y,image.getPixelReader().getArgb(x,y));
                        ImageIO.write(png,"png",Path.of("build-tools",tab+".png").toFile());
                    }
                }
                button(stage,"Focus room");stage.getScene().getRoot().applyCss();
                ((ComboBox<?>)stage.getScene().getRoot().lookup(".combo-box")).getSelectionModel().selectFirst();button(stage,"Start / Resume");
                Alert wait=new Alert(Alert.AlertType.INFORMATION,"Timer test running");wait.initOwner(stage);
                Thread delay=new Thread(()->{try{Thread.sleep(2200);}catch(InterruptedException ignored){}Platform.runLater(()->wait.close());});delay.setDaemon(true);delay.start();wait.showAndWait();
                button(stage,"Pause");button(stage,"End & log session");System.out.println("Timer flow passed");
                button(stage,"Check-in");stage.getScene().getRoot().applyCss();((TextArea)stage.getScene().getRoot().lookup(".text-area")).setText("A small step forward");
                Platform.runLater(()->((Button)dialog(stage).lookupButton(ButtonType.OK)).fire());button(stage,"Save today's check-in");
                button(stage,"Reminders");
                Platform.runLater(()->{
                    DialogPane pane=dialog(stage);javafx.scene.layout.VBox fields=(javafx.scene.layout.VBox)((ScrollPane)pane.getContent()).getContent();((TextField)fields.getChildren().get(1)).setText("Take a stretch");((Button)pane.lookupButton(ButtonType.OK)).fire();
                });button(stage,"+ Add reminder / alarm");
                button(stage,"Sign out");
                try(Store s=new Store(home.resolve(".focusforge-v1"))){var saved=s.load("student");if(saved.goals.size()!=3 || saved.logs.size()!=2 || saved.reflections.size()!=1 || saved.reminders.size()!=1 || saved.tasks.stream().noneMatch(t->t.done))throw new AssertionError("UI goal, completion and time log did not persist");}
                System.out.println("PASS: JavaFX login, sample data, goal creation, manual time log, completion, live timer, check-in, reminder, 9 pages, charts, sign-out, persistence");stage.hide();
            }catch(Throwable t){failure[0]=t;t.printStackTrace();}finally{done.countDown();}
        });
        if(!done.await(45,TimeUnit.SECONDS)){Platform.exit();throw new AssertionError("UI test timed out");}Platform.exit();if(failure[0]!=null)throw new AssertionError(failure[0]);
    }
}
