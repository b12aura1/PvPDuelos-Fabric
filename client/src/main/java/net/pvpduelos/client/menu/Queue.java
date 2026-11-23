package net.pvpduelos.client.menu;

enum Queue {
    RANKED("Ranked", "ranked "),
    UNRANKED("Unranked", "");

    static final int UNRANKED_TINT = 0xFF9FC3E6;

    final String name;
    /** Se antepone al modo en el comando: {@code /pvpduelos ranked mace}. */
    final String prefix;

    Queue(String name, String prefix) {
        this.name = name;
        this.prefix = prefix;
    }
}
