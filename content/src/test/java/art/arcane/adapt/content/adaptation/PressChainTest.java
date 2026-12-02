package art.arcane.adapt.content.adaptation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PressChainTest {
  private static final PlayerRef NOBODY = null;
  private static final Adaptation<?> OWNER = (Adaptation<?>) Proxy.newProxyInstance(PressChainTest.class.getClassLoader(),
      new Class<?>[]{Adaptation.class}, (Object proxy, Method method, Object[] args) ->
          method.getName().equals("getActiveLevel") ? 1 : null);

  @Test
  void runsBeforeHooksThenTheOwnerThenAfterHooks() {
    PressChain chain = new PressChain();
    List<String> order = new ArrayList<>();
    chain.after(OWNER, (PlayerRef player) -> order.add("after"));
    chain.before(OWNER, (PlayerRef player) -> order.add("before"));
    chain.run(OWNER, NOBODY, (PlayerRef player) -> order.add("own"));
    assertEquals(List.of("before", "own", "after"), order);
  }

  @Test
  void aTakeoverThatAnswersStandsInForTheOwnerWhileWatchersStillHear() {
    PressChain chain = new PressChain();
    List<String> order = new ArrayList<>();
    chain.takeover(OWNER, (PlayerRef player) -> {
      order.add("takeover");
      return true;
    });
    chain.takeover(OWNER, (PlayerRef player) -> order.add("later"));
    chain.before(OWNER, (PlayerRef player) -> order.add("before"));
    chain.after(OWNER, (PlayerRef player) -> order.add("after"));
    chain.run(OWNER, NOBODY, (PlayerRef player) -> order.add("own"));
    assertEquals(List.of("before", "takeover", "after"), order);
  }

  @Test
  void anOwnerThatPassesHandsThePressToTheFirstFallbackThatAnswers() {
    PressChain chain = new PressChain();
    List<String> order = new ArrayList<>();
    chain.fallback(OWNER, (PlayerRef player) -> order.add("second"));
    chain.fallback(OWNER, (PlayerRef player) -> order.add("third"));
    chain.offer(OWNER, NOBODY, (PlayerRef player) -> !order.add("own"));
    assertEquals(List.of("own", "second"), order);
  }

  @Test
  void anOwnerThatAnswersKeepsTheFallbacksOut() {
    PressChain chain = new PressChain();
    List<String> order = new ArrayList<>();
    chain.fallback(OWNER, (PlayerRef player) -> order.add("fallback"));
    chain.offer(OWNER, NOBODY, (PlayerRef player) -> order.add("own"));
    assertEquals(List.of("own"), order);
  }

  @Test
  void aTakeoverThatPassesLeavesThePressToTheOwner() {
    PressChain chain = new PressChain();
    List<String> order = new ArrayList<>();
    chain.takeover(OWNER, (PlayerRef player) -> {
      order.add("takeover");
      return false;
    });
    chain.run(OWNER, NOBODY, (PlayerRef player) -> order.add("own"));
    assertEquals(List.of("takeover", "own"), order);
  }

  @Test
  void aCancelledHookNoLongerRuns() {
    PressChain chain = new PressChain();
    List<String> order = new ArrayList<>();
    Subscription hook = chain.before(OWNER, (PlayerRef player) -> order.add("before"));
    hook.cancel();
    hook.cancel();
    chain.run(OWNER, NOBODY, (PlayerRef player) -> order.add("own"));
    assertEquals(List.of("own"), order);
  }
}
