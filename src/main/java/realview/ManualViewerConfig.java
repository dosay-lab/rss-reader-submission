package realview;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.*;

/** Independent D-057 GET-only context; same loopback/Host/origin/path checks as real-view. */
@Configuration(proxyBeanMethods=false)
@EnableAutoConfiguration(excludeName="org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
@Import({RealReadController.class,ManualViewAssets.class})
public class ManualViewerConfig {
 @Bean Filter manualReadBoundary(ManualViewAssets.Descriptor descriptor){
  Filter original=RealViewerConfig.boundary();
  return (request,response,chain)->{((HttpServletResponse)response).setHeader("X-RSS-Input-Kind",descriptor.demo()?"SELF_AUTHORED":"MANUAL_BROWSER");original.doFilter(request,response,chain);};
 }
 @Bean(destroyMethod="close") AutoCloseable manualSessionLifetime(ManualViewAssets.Descriptor descriptor){return descriptor.lease();}
}
