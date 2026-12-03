package com.acme.nubi.platform.reporting.application.internal.queryservices;

import com.acme.nubi.platform.assistivecomunication.domain.model.aggregate.CommunicationBoard;
import com.acme.nubi.platform.assistivecomunication.domain.model.aggregate.Pictogram;
import com.acme.nubi.platform.assistivecomunication.domain.model.entities.MoodCheckIn;
import com.acme.nubi.platform.assistivecomunication.domain.model.entities.PictogramSelection;
import com.acme.nubi.platform.assistivecomunication.domain.model.valueobjects.EmotionalIntensityLevel;
import com.acme.nubi.platform.assistivecomunication.domain.repositories.CommunicationBoardRepository;
import com.acme.nubi.platform.assistivecomunication.domain.repositories.MoodCheckInRepository;
import com.acme.nubi.platform.assistivecomunication.domain.repositories.PictogramSelectionRepository;
import com.acme.nubi.platform.crisismanagement.domain.model.aggregates.SosSession;
import com.acme.nubi.platform.crisismanagement.domain.model.valueobjects.SensoryTrigger;
import com.acme.nubi.platform.crisismanagement.domain.repositories.SosSessionRepository;
import com.acme.nubi.platform.profile.domain.model.aggregates.NeurodivergentProfile;
import com.acme.nubi.platform.profile.domain.repository.ProfileRepository;
import com.acme.nubi.platform.reporting.domain.model.ReportData;
import com.acme.nubi.platform.selfregulation.domain.model.aggregates.CalmSession;
import com.acme.nubi.platform.selfregulation.domain.repositories.CalmSessionRepository;
import com.acme.nubi.platform.supportnetwork.domain.model.aggregates.EpisodeRecord;
import com.acme.nubi.platform.supportnetwork.infrastructure.persistence.jpa.repositories.EpisodeRecordRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Agrega los datos de los demas Bounded Contexts para el informe de progreso.
 *
 * <p>Es de solo lectura y tolerante a que no haya datos: un periodo vacio produce
 * graficas en cero, no un error. Se lee directamente por los repositorios de
 * cada contexto para no duplicar consultas de aplicacion solo para el informe.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportQueryService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");
    private static final int TOP_ACTIVITIES = 8;

    /** Etiquetas en espanol de la escala de animo (mismo orden que el grafico). */
    private static final Map<EmotionalIntensityLevel, String> EMOTION_LABELS = Map.of(
            EmotionalIntensityLevel.CALM, "Calma",
            EmotionalIntensityLevel.RESTLESS, "Inquieto",
            EmotionalIntensityLevel.ALTERED, "Alterado",
            EmotionalIntensityLevel.CRISIS, "Crisis");

    private static final Map<SensoryTrigger, String> TRIGGER_LABELS = Map.of(
            SensoryTrigger.AUDITORY, "Auditivo",
            SensoryTrigger.VISUAL, "Visual",
            SensoryTrigger.TACTILE, "Tactil",
            SensoryTrigger.ROUTINE_CHANGE, "Cambio de rutina",
            SensoryTrigger.CROWD, "Multitud",
            SensoryTrigger.OTHER, "Otro",
            SensoryTrigger.NONE, "Sin detonante");

    private final ProfileRepository profileRepository;
    private final CommunicationBoardRepository boardRepository;
    private final MoodCheckInRepository moodCheckInRepository;
    private final PictogramSelectionRepository selectionRepository;
    private final CalmSessionRepository calmSessionRepository;
    private final SosSessionRepository sosSessionRepository;
    private final EpisodeRecordRepository episodeRecordRepository;

    public ReportData build(Long profileId, int windowDays) {
        int days = Math.max(1, Math.min(windowDays, 365));
        LocalDate today = LocalDate.now();
        LocalDate firstDay = today.minusDays(days - 1L);
        LocalDateTime from = firstDay.atStartOfDay();
        LocalDateTime to = today.plusDays(1).atStartOfDay();

        Optional<CommunicationBoard> board = boardRepository.findByProfileId(
                new com.acme.nubi.platform.assistivecomunication.domain.model.valueobjects.ProfileId(
                        profileId));

        List<MoodCheckIn> moods = board
                .map(b -> moodCheckInRepository.findAllByBoardId(b.getId()))
                .orElse(List.of())
                .stream()
                .filter(m -> inRange(m.getCheckedAt(), from, to))
                .toList();

        List<PictogramSelection> selections = board
                .map(b -> selectionRepository.findAllByBoardId(b.getId()))
                .orElse(List.of())
                .stream()
                .filter(s -> inRange(s.getSelectedAt(), from, to))
                .toList();

        List<SosSession> sosSessions = sosSessionRepository
                .findAllByProfileId(
                        new com.acme.nubi.platform.crisismanagement.domain.model.valueobjects.ProfileId(
                                profileId))
                .stream()
                .filter(s -> inRange(s.getStartedAt(), from, to))
                .toList();

        List<CalmSession> calmSessions = calmSessionRepository
                .findAllByProfileId(
                        new com.acme.nubi.platform.selfregulation.domain.model.valueobjects.ProfileId(
                                profileId))
                .stream()
                .filter(s -> inRange(s.getStartedAt(), from, to))
                .toList();

        List<EpisodeRecord> records = episodeRecordRepository.findAllByProfileId(profileId)
                .stream()
                .filter(r -> inRange(r.getStartedAt(), from, to))
                .toList();

        Map<String, Long> emotions = new LinkedHashMap<>();
        for (EmotionalIntensityLevel level : EmotionalIntensityLevel.values()) {
            emotions.put(EMOTION_LABELS.get(level), 0L);
        }
        moods.forEach(m -> merge(emotions, EMOTION_LABELS.get(m.getLevel())));

        Map<String, Long> sensory = new LinkedHashMap<>();
        for (SensoryTrigger trigger : SensoryTrigger.values()) {
            sensory.put(TRIGGER_LABELS.get(trigger), 0L);
        }
        sosSessions.forEach(s -> merge(sensory, TRIGGER_LABELS.get(s.getTrigger())));

        Map<String, Long> activities = activityFrequency(board.orElse(null), selections);

        Map<String, Long> evolution = new LinkedHashMap<>();
        for (LocalDate day = firstDay; !day.isAfter(today); day = day.plusDays(1)) {
            evolution.put(day.format(DAY), 0L);
        }
        records.forEach(r -> {
            LocalDate day = r.getStartedAt().toLocalDate();
            if (!day.isBefore(firstDay) && !day.isAfter(today)) {
                merge(evolution, day.format(DAY));
            }
        });

        return new ReportData(
                profileId,
                childName(profileId),
                days,
                firstDay.format(DAY),
                today.format(DAY),
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")),
                emotions,
                sensory,
                activities,
                evolution,
                moods.size(),
                sosSessions.size(),
                calmSessions.size(),
                records.size());
    }

    /** Uso del tablero CAA: los pictogramas mas elegidos en el periodo. */
    private Map<String, Long> activityFrequency(CommunicationBoard board,
                                                List<PictogramSelection> selections) {
        Map<Long, String> labels = new LinkedHashMap<>();
        if (board != null) {
            for (Pictogram pictogram : board.getPictograms()) {
                labels.put(pictogram.getId(), pictogram.getLabel());
            }
        }

        Map<Long, Long> counts = new LinkedHashMap<>();
        selections.forEach(s -> counts.merge(s.getPictogramId(), 1L, Long::sum));

        Map<String, Long> top = new LinkedHashMap<>();
        counts.entrySet().stream()
                .sorted(Map.Entry.<Long, Long>comparingByValue(Comparator.reverseOrder()))
                .limit(TOP_ACTIVITIES)
                .forEach(e -> top.put(
                        labels.getOrDefault(e.getKey(), "Pictograma " + e.getKey()),
                        e.getValue()));

        if (top.isEmpty()) {
            top.put("Sin actividad", 0L);
        }
        return top;
    }

    private String childName(Long profileId) {
        return profileRepository.findById(profileId)
                .map(NeurodivergentProfile::displayName)
                .orElse("Perfil " + profileId);
    }

    private static boolean inRange(LocalDateTime value, LocalDateTime from, LocalDateTime to) {
        return value != null && !value.isBefore(from) && value.isBefore(to);
    }

    private static boolean inRange(Instant value, LocalDateTime from, LocalDateTime to) {
        if (value == null) {
            return false;
        }
        LocalDateTime local = LocalDateTime.ofInstant(value, ZoneId.systemDefault());
        return !local.isBefore(from) && local.isBefore(to);
    }

    private static void merge(Map<String, Long> target, String key) {
        if (key != null) {
            target.merge(key, 1L, Long::sum);
        }
    }
}
