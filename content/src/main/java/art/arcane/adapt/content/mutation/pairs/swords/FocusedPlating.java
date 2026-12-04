package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.sword.SwordsDuelistsFocus;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Agility, third ability: the Armor-Up armor you carry into a duel is held while Duelist's Focus
 * holds, topped back up as Armor-Up drains, and let go when the duel ends.
 */
public final class FocusedPlating extends PairAbility<FocusedPlating.Config> {
  private static final String HOLD_SLOT = "held-plating";
  private static final String PLATING_SLOT = "plating";

  private final Map<UUID, Double> held = new ConcurrentHashMap<>();

  public FocusedPlating(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_chestplate"));
    requires(SwordsDuelistsFocus.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxArmorByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (e.damager() instanceof PlayerRef attacker && e.entity() instanceof LivingRef) {
      tryHold(attacker);
    }
    if (e.entity() instanceof PlayerRef victim) {
      tryHold(victim);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    release(e.player());
  }

  private void tryHold(PlayerRef player) {
    if (held.containsKey(player.uuid()) || getActiveLevel(player) <= 0
        || !SwordsKit.isSword(player.inventory().mainHand()) || plating(player) <= 0D || !SwordsKit.inDuel(player)) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double armor = Math.min(byLevel(getConfig().maxArmorByLevel, use.level()), plating(player));
    if (armor <= 0D || held.putIfAbsent(player.uuid(), armor) != null) {
      return Outcome.MISSED;
    }
    hold(player);
    cue(player.location().add(0, 1, 0), FxCue.of(SwordsPairCues.FOCUSED_PLATING), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.WAX_ON, 6, 0.3D, 0.5D, 0.3D, 0.02D, 0D));
    return Outcome.INSTANT;
  }

  private void hold(PlayerRef player) {
    Double armor = held.get(player.uuid());
    if (armor == null) {
      return;
    }
    if (!player.isOnline() || player.isDead() || getActiveLevel(player) <= 0 || !SwordsKit.inDuel(player)) {
      release(player);
      return;
    }
    double topUp = Math.max(0D, armor - plating(player));
    AdaptAttributeService.get().apply(player, getId().toString(), HOLD_SLOT, Attributes.ARMOR, topUp,
        AttributeOperation.ADD_VALUE);
    AdaptApi.scheduler().runEntity(player, () -> hold(player), getConfig().checkTicks);
  }

  private void release(PlayerRef player) {
    if (held.remove(player.uuid()) != null) {
      AdaptAttributeService.get().remove(player, getId().toString(), HOLD_SLOT, Attributes.ARMOR);
    }
  }

  /** The armor Armor-Up's plating gives the player now. */
  private static double plating(PlayerRef player) {
    Id key = AdaptAttributeService.get().modifierKey(AgilityArmorUp.ID.toString(), PLATING_SLOT);
    AttributeMod mod = player.hasAttribute(Attributes.ARMOR) ? player.modifier(Attributes.ARMOR, key) : null;
    return mod == null ? 0D : Math.max(0D, mod.amount());
  }

  @ConfigDescription("Duelist's Focus holds the Armor-Up armor you ran in with until the duel ends.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Armor-Up armor held through a duel, at levels 1, 2 and 3.", impact = "Higher values keep more armor for the fight.")
    double[] maxArmorByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Ticks between checks that top the held armor up and see whether the duel ended.", impact = "Lower values react faster and cost a little more.")
    int checkTicks = 10;
  }
}
