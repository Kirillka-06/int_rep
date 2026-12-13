package ru.kiryu.demo.userinterface.implementation.web;

import org.apache.catalina.Context;
import org.apache.catalina.LifecycleException;
import org.apache.catalina.startup.Tomcat;
import ru.kiryu.demo.service.StudyService;
import ru.kiryu.demo.userinterface.UserInterface;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * Веб-интерфейс: встроенный Tomcat, сервлеты и JSP-страницы. Работает только через {@link StudyService},
 * как и консольный интерфейс. Страницы лежат в ресурсах ({@code /webapp}); при запуске они копируются
 * во временную папку, потому что Tomcat читает страницы из каталога.
 */
public class WebInterface implements UserInterface {

    /** Сервис рассчитан на один поток, а Tomcat обслуживает запросы параллельно: ходим в сервис по одному. */
    static final Object LOCK = new Object();

    private static final List<String> FILES = List.of(
            "header.jspf", "footer.jspf", "style.css",
            "tree.jsp", "card.jsp", "move.jsp", "search.jsp", "schedule.jsp", "review.jsp", "error.jsp");

    private static volatile StudyService instance;

    private final StudyService service;
    private final int port;
    private final PrintStream out;

    public WebInterface(StudyService service, int port, PrintStream out) {
        this.service = service;
        this.port = port;
        this.out = out;
    }

    static StudyService service() {
        return instance;
    }

    @Override
    public void run() {
        instance = service;
        try {
            Path docBase = Files.createTempDirectory("spaced-repetition-web");
            copyPages(docBase);

            Tomcat tomcat = new Tomcat();
            tomcat.setBaseDir(docBase.resolve("tomcat").toString());
            tomcat.setPort(port);
            tomcat.getConnector();

            Context context = tomcat.addWebapp("", docBase.toString());
            context.setRequestCharacterEncoding("UTF-8");
            context.setResponseCharacterEncoding("UTF-8");
            register(tomcat, context, "home", new HomeServlet(), "");
            register(tomcat, context, "tree", new TreeServlet(), "/tree");
            register(tomcat, context, "card", new CardServlet(), "/card");
            register(tomcat, context, "move", new MoveServlet(), "/move");
            register(tomcat, context, "search", new SearchServlet(), "/search");
            register(tomcat, context, "schedule", new ScheduleServlet(), "/schedule");
            register(tomcat, context, "review", new ReviewServlet(), "/review");
            register(tomcat, context, "action", new ActionServlet(), "/action");

            tomcat.start();
            out.println("Web interface: http://localhost:" + port + "/   (Ctrl+C to stop)");
            tomcat.getServer().await();
            tomcat.stop();
            tomcat.destroy();
        } catch (IOException | LifecycleException e) {
            throw new IllegalStateException("Could not start the web server on port " + port + ": " + e.getMessage(), e);
        }
    }

    private static void register(Tomcat tomcat, Context context, String name,
                                 jakarta.servlet.Servlet servlet, String mapping) {
        Tomcat.addServlet(context, name, servlet);
        context.addServletMappingDecoded(mapping, name);
    }

    private static void copyPages(Path target) throws IOException {
        for (String file : FILES) {
            try (InputStream in = WebInterface.class.getResourceAsStream("/webapp/" + file)) {
                if (in == null) {
                    throw new IOException("Resource not found: /webapp/" + file);
                }
                Files.copy(in, target.resolve(file), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }
}
