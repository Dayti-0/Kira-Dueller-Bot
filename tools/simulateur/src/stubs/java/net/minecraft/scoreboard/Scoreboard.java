package net.minecraft.scoreboard;

import java.util.Collection;
import java.util.Collections;

public class Scoreboard {
    public ScoreObjective getObjectiveInDisplaySlot(int i) { return null; }
    public Collection<Score> getSortedScores(ScoreObjective o) { return Collections.emptyList(); }
    public ScorePlayerTeam getPlayersTeam(String name) { return null; }
}
