package com.yourco.agro.auth;

import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Finds the open sessions of a person. Sessions live in the memory of this process, so it only knows its own.
 * Shared session storage would need its own index instead.
 */
@Component
public class UserSessions {
  private static final String ATTRIBUTE = UserSessions.class.getName();
  private final Map<Long, Set<Entry>> entries = new ConcurrentHashMap<>();

  void add(Long userId, HttpSession session) {
    session.setAttribute(ATTRIBUTE, new Entry(userId, session));
  }

  void closeOthers(Long userId, HttpSession current) {
    Object currentEntry = current.getAttribute(ATTRIBUTE);
    for (var entry : Set.copyOf(entries.getOrDefault(userId, Set.of()))) {
      if (entry != currentEntry) entry.close();
    }
  }

  /** The container reports when the session gets this entry and when it ends by logout, timeout or closing. */
  private final class Entry implements HttpSessionBindingListener {
    private final Long userId;
    private final HttpSession session;

    private Entry(Long userId, HttpSession session) {
      this.userId = userId;
      this.session = session;
    }

    @Override
    public void valueBound(HttpSessionBindingEvent event) {
      entries.compute(userId, (id, open) -> {
        Set<Entry> updated = open == null ? ConcurrentHashMap.newKeySet() : open;
        updated.add(this);
        return updated;
      });
    }

    @Override
    public void valueUnbound(HttpSessionBindingEvent event) {
      entries.computeIfPresent(userId, (id, open) -> {
        open.remove(this);
        return open.isEmpty() ? null : open;
      });
    }

    private void close() {
      try {
        session.invalidate();
      } catch (IllegalStateException alreadyClosed) {
        // It ended by itself meanwhile, which is the wanted result.
      }
    }
  }
}
