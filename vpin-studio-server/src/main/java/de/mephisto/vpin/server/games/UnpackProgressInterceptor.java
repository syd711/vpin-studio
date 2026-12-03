package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.util.UnpackProgress;
import de.mephisto.vpin.restclient.util.UnpackProgressPoller;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks the unpack progress of all requests that send a progress id, see {@link UnpackProgressPoller}.
 */
@Component
public class UnpackProgressInterceptor implements HandlerInterceptor {
  private final static String ATTRIBUTE = UnpackProgressInterceptor.class.getName();

  private final Map<String, Double> progressById = new ConcurrentHashMap<>();

  /**
   * @return 0 to 1, -1 if nothing has been unpacked yet or null if there is no such request running
   */
  @Nullable
  public Double getProgress(@NonNull String id) {
    return progressById.get(id);
  }

  @Override
  public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull Object handler) {
    String id = request.getHeader(UnpackProgressPoller.HEADER);
    if (id != null) {
      progressById.put(id, -1d);
      request.setAttribute(ATTRIBUTE, UnpackProgress.start(percent -> progressById.put(id, percent)));
    }
    return true;
  }

  @Override
  public void afterCompletion(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull Object handler, @Nullable Exception ex) {
    if (request.getAttribute(ATTRIBUTE) instanceof UnpackProgress progress) {
      progress.close();
      progressById.remove(request.getHeader(UnpackProgressPoller.HEADER));
    }
  }
}
