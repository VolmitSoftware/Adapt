package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.adaptation.crafting.upgraded.Unmaker;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Brewing leading Crafting, third ability: splash and lingering potions you brewed, laid in a crafting grid, craft
 * into one flask. Where it breaks, every grid cell bursts as its own splash, laid out as in the grid and turned to the
 * throw, its cells 3, 4 or 5 blocks apart.
 */
public final class MosaicFlask extends PairAbility<MosaicFlask.Config> {
  static final DataKey<String> CELLS = DataKey.adapt("mosaic_cells", DataCodecs.STRING);
  private static final Id SPLASH = Id.minecraft("splash_potion");
  private static final Id LINGERING = Id.minecraft("lingering_potion");
  private static final Id BREAK = Id.minecraft("entity.splash_potion.break");
  private static final int MIN_CELLS = 2;
  private static final int MAX_CELLS = 9;
  private static final String RECIPE_PREFIX = "brewing-mosaic-flask-";
  private final List<Subscription> guards = new ArrayList<>(2);

  public MosaicFlask(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
    Ingredient thrown = new Ingredient.AnyOf(Set.of(SPLASH, LINGERING));
    for (int count = MIN_CELLS; count <= MAX_CELLS; count++) {
      List<Ingredient> cells = new ArrayList<>(count);
      for (int cell = 0; cell < count; cell++) {
        cells.add(thrown);
      }
      registerRecipe(RecipeSpec.shapeless(recipe(count), cells, AdaptApi.platform().host().items().create(SPLASH, 1)));
    }
    guards.add(Unmaker.deny(MosaicFlask::isFlask));
    guards.add(GrandArtisan.noRefund(MosaicFlask::isFlask));
  }

  @Override
  public void unregister() {
    guards.forEach(Subscription::cancel);
    guards.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().cellsByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().spacingByLevel, level)), 2);
  }

  static Id recipe(int cells) {
    return Id.adapt(RECIPE_PREFIX + cells);
  }

  static boolean isFlask(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && item.data().has(CELLS);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemCraftEvent e) {
    if (mine(e.recipeKey())) {
      int level = getActiveLevel(e.player());
      ItemRef flask = level > 0 ? flask(e.player(), e.matrix(), level) : null;
      e.setResult(flask == null ? AdaptApi.platform().host().items().empty() : flask);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(CraftItemEvent e) {
    if (!mine(e.recipeKey())) {
      return;
    }
    int level = getActiveLevel(e.player());
    if (level <= 0 || flask(e.player(), e.matrix(), level) == null
        || !fire(e.player(), null, e.player().location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PotionSplashEvent e) {
    ItemRef item = isFlask(e.item()) ? e.item() : e.potion().item();
    if (!isFlask(item)) {
      return;
    }
    e.setCancelled(true);
    List<Cell> cells = Cell.readAll(item.data().get(CELLS));
    if (!cells.isEmpty() && e.potion().shooter() instanceof PlayerRef thrower && getActiveLevel(thrower) > 0) {
      fire(thrower, null, e.potion().location(), false, new Burst(e, cells));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftItemEvent craft = context(CraftItemEvent.class);
    if (craft != null) {
      ItemRef flask = flask(use.player(), craft.matrix(), use.level());
      if (flask == null) {
        return Outcome.MISSED;
      }
      craft.setCurrentItem(flask);
      return Outcome.QUIET;
    }
    Burst burst = context(Burst.class);
    if (burst == null) {
      return Outcome.MISSED;
    }
    land(use.player(), burst.splash().potion(), burst.cells(), use.level());
    return Outcome.QUIET;
  }

  /** The flask the grid crafts for {@code player} at {@code level}, or null when the bench refuses the grid. */
  @Nullable ItemRef flask(PlayerRef player, List<ItemRef> matrix, int level) {
    int width = matrix.size() <= 4 ? 2 : 3;
    List<Cell> cells = new ArrayList<>();
    for (int index = 0; index < matrix.size(); index++) {
      ItemRef cell = matrix.get(index);
      if (cell == null || cell.isEmpty()) {
        continue;
      }
      List<EffectInstance> effects = Brews.effects(cell);
      if ((!SPLASH.equals(cell.type()) && !LINGERING.equals(cell.type())) || !Brews.brewedBy(cell, player)
          || BrewingDoses.opened(cell) || effects.isEmpty() || isFlask(cell)) {
        return null;
      }
      cells.add(new Cell(index / width - (width - 1) / 2D, index % width - (width - 1) / 2D,
          LINGERING.equals(cell.type()), List.copyOf(effects)));
    }
    if (cells.size() < MIN_CELLS || cells.size() > byLevel(getConfig().cellsByLevel, level)) {
      return null;
    }
    ItemRef flask = AdaptApi.platform().host().items().create(SPLASH, 1);
    flask.setPotionContents(PotionContents.EMPTY.withColor(BrewFx.color(cells.getFirst().effects())));
    flask.setDisplayName(Text.key(PairMessages.signatureKey(getSlot()) + ".flask").with("cells", cells.size()).resolve());
    flask.data().set(CELLS, Cell.writeAll(cells));
    return flask;
  }

  /** Bursts every cell where {@code potion} broke, the centre first and outward. */
  void land(PlayerRef thrower, EntityRef potion, List<Cell> cells, int level) {
    Loc impact = potion.location();
    Vec3 forward = heading(potion, thrower);
    Vec3 right = new Vec3(-forward.z(), 0D, forward.x());
    double spacing = byLevel(getConfig().spacingByLevel, level);
    double radius = getConfig().splashRadius;
    List<Cell> order = new ArrayList<>(cells);
    order.sort(Comparator.comparingDouble((Cell cell) -> cell.row() * cell.row() + cell.column() * cell.column()));
    Set<UUID> instantHit = new HashSet<>();
    StringBuilder layout = new StringBuilder();
    for (Cell cell : order) {
      Vec3 offset = right.multiply(cell.column() * spacing).add(forward.multiply(-cell.row() * spacing));
      Loc at = impact.add(offset);
      List<EffectInstance> lasting = new ArrayList<>();
      List<EffectInstance> instants = new ArrayList<>();
      for (EffectInstance effect : cell.effects()) {
        (Brews.instant(effect.type()) ? instants : lasting).add(effect);
      }
      if (!lasting.isEmpty()) {
        if (!cell.lingering()) {
          clampPlayers(Brews.burst(this, thrower, at, radius, lasting, false));
        } else if (CloudPort.current().available()) {
          Brews.burst(this, thrower, at, radius, lasting, true);
        } else {
          pulse(thrower, at, radius, lasting);
        }
      }
      if (!instants.isEmpty()) {
        for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, radius / 2D, radius)) {
          if (entity instanceof LivingRef target && target.isValid() && !target.uuid().equals(thrower.uuid())
              && at.distance(target.location()) < radius && instantHit.add(target.uuid())) {
            Brews.dose(this, thrower, target, target instanceof PlayerRef ? clamped(instants) : instants);
          }
        }
      }
      if (!layout.isEmpty()) {
        layout.append(';');
      }
      layout.append(Math.round(offset.x() * 100D) / 100D).append(',').append(Math.round(offset.z() * 100D) / 100D).append(',')
          .append(BrewFx.color(cell.effects()).packed()).append(',').append(cell.lingering() ? 1 : 0);
    }
    play(thrower, impact, order, layout.toString(), spacing, forward, right);
  }

  /** Where the flask was going when it broke, level; the thrower's facing when it fell straight down. */
  private static Vec3 heading(EntityRef potion, PlayerRef thrower) {
    Vec3 velocity = potion.velocity();
    Vec3 flat = new Vec3(velocity.x(), 0D, velocity.z());
    if (flat.lengthSquared() < 1.0E-4D) {
      Vec3 look = thrower.location().direction();
      flat = new Vec3(look.x(), 0D, look.z());
    }
    return flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flat.normalize();
  }

  /** A lingering cell where the platform has no clouds: the cell pulses its brew a quarter at a time, as a cloud does. */
  private void pulse(PlayerRef thrower, Loc at, double radius, List<EffectInstance> lasting) {
    List<EffectInstance> quarter = new ArrayList<>(lasting.size());
    for (EffectInstance effect : lasting) {
      quarter.add(Brews.stretched(effect, getConfig().pulseShare));
    }
    int pulses = Math.max(1, getConfig().pulseCloudTicks / getConfig().pulseEveryTicks);
    for (int pulse = 0; pulse < pulses; pulse++) {
      AdaptApi.scheduler().runAt(at, () -> {
        if (thrower.isOnline()) {
          clampPlayers(Brews.burst(this, thrower, at, radius, quarter, false));
        }
      }, (long) pulse * getConfig().pulseEveryTicks);
    }
  }

  /** Lowers every effect above the player cap on each player in {@code reached} back to the cap. */
  private void clampPlayers(List<LivingRef> reached) {
    int cap = getConfig().playerAmplifierCap;
    for (LivingRef target : reached) {
      if (!(target instanceof PlayerRef player)) {
        continue;
      }
      for (EffectInstance effect : List.copyOf(player.effects())) {
        if (!effect.isInfinite() && effect.amplifier() > cap && !Brews.instant(effect.type())) {
          player.removeEffect(effect.type());
          player.addEffect(EffectInstance.of(effect.type(), effect.durationTicks(), cap).withAmbient(effect.ambient())
              .withParticles(effect.particles()).withIcon(effect.icon()));
        }
      }
    }
  }

  private List<EffectInstance> clamped(List<EffectInstance> effects) {
    int cap = getConfig().playerAmplifierCap;
    List<EffectInstance> clamped = new ArrayList<>(effects.size());
    for (EffectInstance effect : effects) {
      clamped.add(effect.amplifier() <= cap ? effect : EffectInstance.of(effect.type(), effect.durationTicks(), cap));
    }
    return clamped;
  }

  private void play(PlayerRef thrower, Loc impact, List<Cell> order, String layout, double spacing, Vec3 forward,
                    Vec3 right) {
    FxArgs args = FxArgs.builder().text("cells", layout).number("spacing", spacing).vector("forward", forward)
        .integer("step", getConfig().cueStepTicks).build();
    int loud = getConfig().loudCells;
    cue(impact, new FxCue(BrewingDeclarations.Cues.MOSAIC_FLASK, args), FxPriority.COMBAT, FxKind.AESTHETIC, thrower,
        (FxEmitter fallback) -> {
          for (int index = 0; index < order.size(); index++) {
            Cell cell = order.get(index);
            Vec3 offset = right.multiply(cell.column() * spacing).add(forward.multiply(-cell.row() * spacing));
            Rgb color = BrewFx.color(cell.effects());
            fallback.particle(Particles.dust(color, 1F), getConfig().fallbackDust, offset.x(), 0.2D, offset.z(), 1.2D, 0D);
          }
          for (int index = 0; index < order.size(); index++) {
            fallback.sound(BREAK, index < loud ? 0.9F : 0.35F, 0.95F + index * 0.02F);
          }
        });
    for (Cell cell : order) {
      Vec3 offset = right.multiply(cell.column() * spacing).add(forward.multiply(-cell.row() * spacing));
      GuardFx.packCard(this, impact.add(offset).add(0D, 0.1D, 0D), thrower, PackLook.SPLASH_HOOP,
          BrewFx.color(cell.effects()), getConfig().packRingSize, Quat.axisAngle(1F, 0F, 0F, (float) (Math.PI / 2D)),
          getConfig().packRingTicks, (PlayerRef viewer) -> true);
    }
  }

  private static boolean mine(@Nullable Id recipe) {
    return recipe != null && recipe.path().startsWith(RECIPE_PREFIX) && Id.adapt(recipe.path()).equals(recipe);
  }

  private record Burst(PotionSplashEvent splash, List<Cell> cells) {
  }

  /**
   * One grid cell: its row and column counted from the grid's centre (the top row is negative, lying ahead of the
   * break), whether it leaves a cloud, and the effects it bursts with.
   */
  record Cell(double row, double column, boolean lingering, List<EffectInstance> effects) {
    static String writeAll(List<Cell> cells) {
      StringBuilder text = new StringBuilder();
      for (Cell cell : cells) {
        if (!text.isEmpty()) {
          text.append('/');
        }
        text.append(cell.row()).append(';').append(cell.column()).append(';').append(cell.lingering() ? 'L' : 'S');
        for (EffectInstance effect : cell.effects()) {
          text.append(';').append(effect.type()).append(',').append(effect.amplifier()).append(',')
              .append(effect.durationTicks());
        }
      }
      return text.toString();
    }

    static List<Cell> readAll(@Nullable String text) {
      if (text == null || text.isEmpty()) {
        return List.of();
      }
      List<Cell> cells = new ArrayList<>();
      try {
        for (String part : text.split("/")) {
          String[] fields = part.split(";");
          if (fields.length < 4) {
            return List.of();
          }
          List<EffectInstance> effects = new ArrayList<>(fields.length - 3);
          for (int index = 3; index < fields.length; index++) {
            String[] effect = fields[index].split(",");
            Id type = effect.length == 3 ? Id.tryParse(effect[0]) : null;
            if (type == null) {
              return List.of();
            }
            effects.add(EffectInstance.of(type, Integer.parseInt(effect[2]), Integer.parseInt(effect[1])));
          }
          cells.add(new Cell(Double.parseDouble(fields[0]), Double.parseDouble(fields[1]), "L".equals(fields[2]),
              List.copyOf(effects)));
        }
      } catch (NumberFormatException malformed) {
        return List.of();
      }
      return List.copyOf(cells);
    }
  }

  @ConfigDescription("Splash and lingering potions you brewed craft into one flask that bursts in the shape they were laid in the grid.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most potions one flask holds at levels 1, 2 and 3.", impact = "Higher values cover more ground per throw.")
    int[] cellsByLevel = {3, 5, 9};
    @ConfigDoc(value = "Blocks between the centres of two neighbouring cells at levels 1, 2 and 3.", impact = "Higher values spread the cells wider, with gaps between them.")
    double[] spacingByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Reach of each cell's splash in blocks; a vanilla splash reaches 4.", impact = "Higher values make each cell cover more.")
    double splashRadius = 4D;
    @ConfigDoc(value = "Highest effect level index a cell gives a player; 1 is level II, the vanilla potion maximum.", impact = "Higher values let cells hit players harder.")
    int playerAmplifierCap = 1;
    @ConfigDoc(value = "Ticks a lingering cell keeps pulsing where the platform has no clouds.", impact = "Higher values keep the cell active longer.")
    int pulseCloudTicks = 600;
    @ConfigDoc(value = "Ticks between two pulses of a lingering cell where the platform has no clouds.", impact = "Lower values pulse more often.")
    int pulseEveryTicks = 20;
    @ConfigDoc(value = "Share of each lasting effect's length one pulse gives.", impact = "Higher values make each pulse last longer.")
    double pulseShare = 0.25D;
    @ConfigDoc(value = "Ticks between two rings landing, from the centre outward.", impact = "Higher values draw the layout more slowly.")
    int cueStepTicks = 1;
    @ConfigDoc(value = "Cells whose breaking sound plays at full volume; the rest play softly.", impact = "Higher values make big flasks louder.")
    int loudCells = 3;
    @ConfigDoc(value = "Coloured dust particles a plain client sees per cell.", impact = "Higher values show thicker bursts without the Adapt client.")
    int fallbackDust = 10;
    @ConfigDoc(value = "Size of each cell's pack ring, in blocks.", impact = "Higher values draw wider rings.")
    double packRingSize = 3D;
    @ConfigDoc(value = "Ticks each pack ring stays.", impact = "Higher values keep the rings longer.")
    int packRingTicks = 10;
  }
}
