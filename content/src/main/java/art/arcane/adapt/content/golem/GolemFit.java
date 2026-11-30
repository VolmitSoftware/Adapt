package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.text.Text;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Which golem bodies take a Golemancy item, read from the same rules the binding, the golem window and the rune slots
 * check: {@link GolemSettings#allows} for cores, {@link GolemRunes#blocked} for runes. Tooltips, the guide and refusals
 * all name bodies through {@link #line}, so the words follow the rule.
 */
public final class GolemFit {
  private GolemFit() {
  }

  /** The bodies {@code core} can be bound into or slotted into. */
  public static Set<GolemBody> core(GolemSettings settings, GolemCoreType core) {
    Set<GolemBody> bodies = EnumSet.noneOf(GolemBody.class);
    for (GolemBody body : GolemBody.values()) {
      if (settings.allows(body, core)) {
        bodies.add(body);
      }
    }
    return bodies;
  }

  /** The bodies in which runes of {@code aspect} work. */
  public static Set<GolemBody> rune(GolemRuneType aspect) {
    Set<GolemBody> bodies = EnumSet.noneOf(GolemBody.class);
    for (GolemBody body : GolemBody.values()) {
      if (!GolemRunes.blocked(body).contains(aspect)) {
        bodies.add(body);
      }
    }
    return bodies;
  }

  /** The bodies a Masterwork Heart designates: every one. */
  public static Set<GolemBody> masterworkHeart() {
    return EnumSet.allOf(GolemBody.class);
  }

  /** "Fits: Iron, Copper", "Fits: any golem" or "Fits: no golem". */
  public static Text line(Set<GolemBody> bodies) {
    if (bodies.size() == GolemBody.values().length) {
      return Text.key("adapt.golemancy.fits.any");
    }
    if (bodies.isEmpty()) {
      return Text.key("adapt.golemancy.fits.none");
    }
    return Text.key("adapt.golemancy.fits.some").with("bodies", names(bodies));
  }

  /** Why a {@code body} golem refuses {@code core}, naming the bodies it fits. */
  public static Text coreRefusal(GolemBody body, GolemCoreType core) {
    return Text.key("adapt.golemancy.binding.core_not_allowed").with("body", body.displayName()).with("core", core.displayName())
        .with("fits", line(without(core(GolemancyRuntime.settings(), core), body)));
  }

  /** Why {@code aspect} runes do nothing in a {@code body} golem, naming the bodies they work in; {@code key} picks the wording. */
  public static Text runeRefusal(String key, GolemRuneType aspect, GolemBody body) {
    return Text.key(key).with("aspect", aspect.displayName()).with("body", body.displayName()).with("fits", line(without(rune(aspect), body)));
  }

  /** {@code bodies} less the one that just refused, which a refusal proves the item does not fit. */
  private static Set<GolemBody> without(Set<GolemBody> bodies, GolemBody refused) {
    Set<GolemBody> left = EnumSet.noneOf(GolemBody.class);
    left.addAll(bodies);
    left.remove(refused);
    return left;
  }

  /** The bodies' names in body order as one list, resolved in the language the text is shown in. */
  public static Text names(Set<GolemBody> bodies) {
    List<Text> names = new ArrayList<>(bodies.size());
    for (GolemBody body : GolemBody.values()) {
      if (bodies.contains(body)) {
        names.add(body.displayName());
      }
    }
    Text list = names.getLast();
    for (int index = names.size() - 2; index >= 0; index--) {
      list = Text.key("adapt.golemancy.fits.list").with("first", names.get(index)).with("rest", list);
    }
    return list;
  }
}
