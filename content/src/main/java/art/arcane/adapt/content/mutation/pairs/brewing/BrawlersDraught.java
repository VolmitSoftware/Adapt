package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.adaptation.brewing.BrewResults;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Unarmed, second ability: an iron ingot brews a Strength potion into a Brawler's Draught. Its
 * Strength, one level above the brew, only works while your hands are empty, so it is given as the bonus damage
 * Strength would add to each bare-hand hit.
 */
public final class BrawlersDraught extends PairAbility<BrawlersDraught.Config> {
  static final DataKey<Integer> BRAWL_TICKS = DataKey.adapt("brawlers_draught_ticks", DataCodecs.INT);
  static final DataKey<Integer> BRAWL_LEVEL = DataKey.adapt("brawlers_draught_level", DataCodecs.INT);
  private static final double STRENGTH_PER_LEVEL = 3D;
  private final BrewingRecipe recipe;
  private final Map<UUID, Brawl> brawls = new ConcurrentHashMap<>();

  public BrawlersDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_nugget"));
    ItemRef draught = BrewResults.result(AdaptIds.Potions.BRAWLERS_DRAUGHT, () -> Potions.of(Potions.Type.REGULAR)
        .setName(Text.key(PairMessages.signatureKey(slot) + ".name").resolve()).setColor(Rgb.of(0x8B4513)).build());
    draught.data().set(BRAWL_TICKS, 1200);
    draught.data().set(BRAWL_LEVEL, 2);
    recipe = new BrewingRecipe(Id.adapt("brewing-brawlers-draught"), Id.minecraft("iron_ingot"),
        Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("strength")), draught, 400, 20);
    registerBrewingRecipe(recipe);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().strengthLevelByLevel, level)), 1);
    statLore(v, Format.duration(byLevel(getConfig().baseTicksByLevel, level) * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(AdaptBrewCompleteEvent e) {
    PlayerRef brewer = StandBrews.recipe(this, e) == null ? null : StandBrews.brewer(e);
    Optional<BrewingStandRef> stand = StandBrews.stand(e);
    int level = brewer == null ? 0 : getActiveLevel(brewer);
    if (stand.isEmpty() || level <= 0) {
      return;
    }
    for (int slot : StandBrews.filled(stand.get(), recipe)) {
      ItemRef bottle = stand.get().bottle(slot);
      bottle.data().set(BRAWL_TICKS, byLevel(getConfig().baseTicksByLevel, level));
      bottle.data().set(BRAWL_LEVEL, byLevel(getConfig().strengthLevelByLevel, level));
      stand.get().setBottle(slot, bottle);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    if (!e.isCancelled() && e.item().data().has(BRAWL_TICKS) && getActiveLevel(e.player()) > 0) {
      fire(e.player(), null, e.player().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || brawls.isEmpty()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e);
    Brawl brawl = combat == null || (combat.mainHand() != null && !combat.mainHand().isEmpty()) ? null : brawls.get(combat.attacker().uuid());
    if (brawl == null) {
      return;
    }
    if (brawl.until() < System.currentTimeMillis()) {
      brawls.remove(combat.attacker().uuid(), brawl);
      return;
    }
    e.setDamage(e.damage() + (STRENGTH_PER_LEVEL * brawl.strength()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    brawls.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    long millis = e.item().data().getOrDefault(BRAWL_TICKS, 0) * 50L;
    int strength = e.item().data().getOrDefault(BRAWL_LEVEL, 1);
    long now = System.currentTimeMillis();
    brawls.put(use.player().uuid(), new Brawl(strength, now + millis));
    HudStatus.duration(use.player().uuid(), this, now, millis);
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.BRAWLER_GRIP), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) ->
            fallback.particle(Particles.WAX_OFF, 2, 0.29, 0.92, 0, 0.07, 0.01));
    return Outcome.INSTANT;
  }

  private record Brawl(int strength, long until) {
  }

  @ConfigDescription("An iron ingot brews Strength into a Brawler's Draught that only works with empty hands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Strength level the draught gives bare hands at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    int[] strengthLevelByLevel = {2, 2, 3};
    @ConfigDoc(value = "How long a draught lasts when brewed at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the fists strong longer.")
    int[] baseTicksByLevel = {1800, 2700, 3600};
  }
}
