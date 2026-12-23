package com.krikbuzzlive.config;

import com.krikbuzzlive.entity.Match;
import com.krikbuzzlive.entity.MatchPlayer;
import com.krikbuzzlive.entity.Role;
import com.krikbuzzlive.entity.User;
import com.krikbuzzlive.repository.MatchPlayerRepository;
import com.krikbuzzlive.repository.MatchRepository;
import com.krikbuzzlive.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Component
public class DataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final MatchRepository matchRepository;
    private final MatchPlayerRepository playerRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties appProperties;

    public DataSeeder(
        MatchRepository matchRepository,
        MatchPlayerRepository playerRepository,
        UserRepository userRepository,
        PasswordEncoder passwordEncoder,
        AppProperties appProperties
    ) {
        this.matchRepository = matchRepository;
        this.playerRepository = playerRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.appProperties = appProperties;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seedAdminFromEnv();
        seedDemoMatch();
    }

    private void seedAdminFromEnv() {
        String email = appProperties.getAdmin().getEmail();
        String password = appProperties.getAdmin().getPassword();
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            log.info("No ADMIN_EMAIL / ADMIN_PASSWORD configured; skipping admin seed.");
            return;
        }
        String normalized = email.trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalized)) {
            return;
        }
        User admin = new User(normalized, appProperties.getAdmin().getName(), passwordEncoder.encode(password), Role.ADMIN);
        userRepository.save(admin);
        log.info("Seeded ADMIN account for {}", normalized);
    }

    private void seedDemoMatch() {
        String demoId = appProperties.getSimulator().getDefaultMatchId();
        if (matchRepository.existsById(demoId)) {
            return;
        }

        Match match = new Match();
        match.setId(demoId);
        match.setTitle("Mumbai Mavericks vs Bengaluru Blazers");
        match.setVenue("Wankhede Broadcast Arena, Mumbai");
        match.setFormat("T20");
        match.setOversLimit(appProperties.getSimulator().getOversLimit());
        match.setTeamAName("Mumbai Mavericks");
        match.setTeamAShort("MMV");
        match.setTeamAColor("#00E676");
        match.setTeamBName("Bengaluru Blazers");
        match.setTeamBShort("BLZ");
        match.setTeamBColor("#38BDF8");
        match.setStatus("LIVE");
        match.setCycle(1);
        match.setInnings(1);
        match.setBattingTeam("MMV");
        match.setBowlingTeam("BLZ");
        match.setResultText("MMV batting • Innings 1");
        match.setUpdatedAt(Instant.now());
        matchRepository.saveAndFlush(match);

        List<MatchPlayer> squad = new ArrayList<>();
        // Team A: MMV
        squad.add(new MatchPlayer(demoId, "MMV", "Rohan Sharma", "BAT", 1));
        squad.add(new MatchPlayer(demoId, "MMV", "Ishan Verma", "WK", 2));
        squad.add(new MatchPlayer(demoId, "MMV", "Surya Nair", "BAT", 3));
        squad.add(new MatchPlayer(demoId, "MMV", "Tilak Rao", "BAT", 4));
        squad.add(new MatchPlayer(demoId, "MMV", "Hardik Joshi", "AR", 5));
        squad.add(new MatchPlayer(demoId, "MMV", "Tim Brooks", "AR", 6));
        squad.add(new MatchPlayer(demoId, "MMV", "Kunal Patel", "AR", 7));
        squad.add(new MatchPlayer(demoId, "MMV", "Jasprit Singh", "BOWL", 8));
        squad.add(new MatchPlayer(demoId, "MMV", "Piyush Kulkarni", "BOWL", 9));
        squad.add(new MatchPlayer(demoId, "MMV", "Akash Yadav", "BOWL", 10));
        squad.add(new MatchPlayer(demoId, "MMV", "Trent Miller", "BOWL", 11));

        // Team B: BLZ
        squad.add(new MatchPlayer(demoId, "BLZ", "Virat Mehta", "BAT", 1));
        squad.add(new MatchPlayer(demoId, "BLZ", "Faf Carter", "BAT", 2));
        squad.add(new MatchPlayer(demoId, "BLZ", "Rajat Desai", "BAT", 3));
        squad.add(new MatchPlayer(demoId, "BLZ", "Glenn Hughes", "AR", 4));
        squad.add(new MatchPlayer(demoId, "BLZ", "Dinesh Shetty", "WK", 5));
        squad.add(new MatchPlayer(demoId, "BLZ", "Cam Green", "AR", 6));
        squad.add(new MatchPlayer(demoId, "BLZ", "Mahipal Rana", "AR", 7));
        squad.add(new MatchPlayer(demoId, "BLZ", "Mohammad Siraj", "BOWL", 8));
        squad.add(new MatchPlayer(demoId, "BLZ", "Yash Thakur", "BOWL", 9));
        squad.add(new MatchPlayer(demoId, "BLZ", "Karn Iyer", "BOWL", 10));
        squad.add(new MatchPlayer(demoId, "BLZ", "Lockie Reid", "BOWL", 11));

        List<MatchPlayer> savedPlayers = playerRepository.saveAllAndFlush(squad);

        List<MatchPlayer> mmv = savedPlayers.stream().filter(p -> "MMV".equals(p.getTeamShort())).toList();
        List<MatchPlayer> blz = savedPlayers.stream().filter(p -> "BLZ".equals(p.getTeamShort())).toList();

        match.setStrikerId(mmv.get(0).getId());
        match.setNonStrikerId(mmv.get(1).getId());
        match.setBowlerId(blz.get(blz.size() - 1).getId());
        matchRepository.saveAndFlush(match);

        log.info("Seeded live demo match '{}' ({} vs {})", demoId, match.getTeamAShort(), match.getTeamBShort());
    }
}
