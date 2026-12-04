package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Golemancy leading Swords, second ability: when a Guardian golem takes a hit meant for you, your Riposte Window opens
 * on that attacker as if you had blocked it.
 */
public final class GolemRiposte extends PairAbility<GolemRiposte.Config> {
  private static final Rgb WINDOW = new Rgb(255, 230, 120);
  private final Map<UUID, Window> windows = playerState();

  public GolemRiposte(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(SwordsRiposteWindow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().coverRadius, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void guarded(EntityDamageByEntityEvent e) {
    Golems.Hit hit = Golems.struck(e);
    if (hit == null || hit.other() instanceof PlayerRef || !Golems.runs(hit.golem(), GolemCoreType.GUARDIAN)
        || getActiveLevel(hit.owner()) <= 0 || riposte(hit.owner()) == null) {
      return;
    }
    double reach = getConfig().coverRadius;
    if (!hit.owner().location().sameWorld(hit.body().location())
        || hit.owner().location().distanceSquared(hit.body().location()) > reach * reach) {
      return;
    }
    fire(hit.owner(), hit.other(), hit.body().location(), false);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void strike(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Window window = windows.get(player.uuid());
    if (window == null || !window.attacker().equals(target.uuid()) || !ItemKinds.isSword(player.inventory().mainHand())) {
      return;
    }
    windows.remove(player.uuid());
    if (System.currentTimeMillis() > window.until()) {
      return;
    }
    e.setDamage(e.damage() * (1D + window.bonus()));
    cue(target.location().add(0, 1, 0), new FxCue(GolemancyDeclarations.CUE_RIPOSTE_STRIKE, FxArgs.builder()
            .vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.CRIT, 10, 0.3D));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    LivingRef attacker = use.target();
    SwordsRiposteWindow riposte = riposte(owner);
    if (attacker == null || riposte == null) {
      return Outcome.MISSED;
    }
    int level = Golems.level(riposte, owner);
    windows.put(owner.uuid(), new Window(attacker.uuid(), System.currentTimeMillis() + riposte.getWindowMillis(level),
        riposte.getDamageBonus(level)));
    if (!MarkViews.entity(getId().toString(), "window", owner, attacker, WINDOW, (int) (riposte.getWindowMillis(level) / 50L))) {
      fx(owner.location().add(0, 1, 0), FxPriority.TRANSITION, FxKind.FUNCTIONAL, owner).burst(Particles.ENCHANT, 8, 0.5D);
    }
    return Outcome.INSTANT;
  }

  private static @Nullable SwordsRiposteWindow riposte(PlayerRef owner) {
    SwordsRiposteWindow riposte = PairAbility.owned(SwordsRiposteWindow.ID, SwordsRiposteWindow.class);
    return Golems.level(riposte, owner) > 0 ? riposte : null;
  }

  private record Window(UUID attacker, long until, double bonus) {
  }

  @ConfigDescription("When a Guardian golem near you takes a hit, your Riposte Window opens on the attacker.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you within which a Guardian's hit counts as meant for you.", impact = "Higher values open the window from farther Guardians.")
    double coverRadius = 8D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
