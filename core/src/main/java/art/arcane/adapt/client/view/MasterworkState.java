package art.arcane.adapt.client.view;

/**
 * Where one skill stands on Masterwork for one player, decided by the server. {@link #HIDDEN} offers nothing, as for a
 * player without the permission or a server that sends no masterwork state.
 */
public enum MasterworkState {
  HIDDEN,
  AVAILABLE,
  LEVEL_TOO_LOW,
  MUTATED,
  MASTERWORKED;

  public boolean masterworked() {
    return this == MASTERWORKED;
  }

  /** Whether the skill page shows a Masterwork control: offered, refused with a reason, or done. */
  public boolean shown() {
    return this != HIDDEN;
  }
}
