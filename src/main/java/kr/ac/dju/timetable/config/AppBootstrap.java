package kr.ac.dju.timetable.config;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;
import java.sql.DriverManager;
import java.time.Clock;
import kr.ac.dju.timetable.dao.CatalogDao;
import kr.ac.dju.timetable.dao.CatalogImportDao;
import kr.ac.dju.timetable.dao.RequestDao;
import kr.ac.dju.timetable.dao.StudentDao;
import kr.ac.dju.timetable.dao.VisitDao;
import kr.ac.dju.timetable.dao.WorkspaceDao;
import kr.ac.dju.timetable.service.VisitTracker;
import kr.ac.dju.timetable.web.Json;

@WebListener
public final class AppBootstrap implements ServletContextListener {
    @Override
    public void contextInitialized(ServletContextEvent event) {
        var context = event.getServletContext();
        Database database = null;
        try {
            Settings settings = new Settings(context);
            database = new Database(settings);
            CatalogDao catalog = new CatalogDao(database);
            catalog.seedIfEmpty(context, Json.GSON);
            context.setAttribute(Database.class.getName(), database);
            context.setAttribute(StudentDao.class.getName(), new StudentDao(database));
            context.setAttribute(WorkspaceDao.class.getName(), new WorkspaceDao(database));
            context.setAttribute(RequestDao.class.getName(), new RequestDao(database));
            context.setAttribute(VisitDao.class.getName(), new VisitDao(database,
                    settings.get("TIMETABLE_UNCOUNTED_STUDENTS", "visits.uncounted", "")));
            context.setAttribute(VisitTracker.class.getName(), new VisitTracker(Clock.systemDefaultZone()));
            context.setAttribute(CatalogDao.class.getName(), catalog);
            context.setAttribute(CatalogImportDao.class.getName(), new CatalogImportDao(database, catalog));
        } catch (Exception error) {
            if (database != null) database.close();
            context.log("Database initialization failed", error);
            throw new IllegalStateException("Database initialization failed", error);
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        ClassLoader loader = getClass().getClassLoader();
        if (event.getServletContext().getAttribute(Database.class.getName()) instanceof Database database) database.close();
        try {
            Class.forName("com.mysql.cj.jdbc.AbandonedConnectionCleanupThread")
                    .getMethod("checkedShutdown").invoke(null);
            var drivers = DriverManager.getDrivers();
            while (drivers.hasMoreElements()) {
                var driver = drivers.nextElement();
                if (driver.getClass().getClassLoader() == loader) DriverManager.deregisterDriver(driver);
            }
        } catch (Exception error) {
            event.getServletContext().log("JDBC cleanup failed", error);
        }
    }
}
