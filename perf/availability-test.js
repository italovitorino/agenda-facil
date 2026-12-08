// =============================================================================
// AgendaFácil - Teste de desempenho do endpoint GET /appointments/availability (RF05)
//
// Uso (via scripts run-experiment.ps1 / run-experiment.sh):
//   EXPERIMENT=A  -> 10 usuários virtuais simultâneos durante 1 minuto
//   EXPERIMENT=B  -> 30 usuários virtuais simultâneos durante 1 minuto
//   EXPERIMENT=WARMUP -> aquecimento da JVM (20 VUs, 60 s), descartado
//   START_DATE=aaaa-mm-dd -> primeiro dos 365 dias semeados (obrigatório; definido pelos scripts)
//
// Aquecimento: uma primeira rodada com 15 s de aquecimento mostrou que a JVM ainda estava
// sendo otimizada pelo JIT durante a medição (ver docs/desempenho.md). Por isso o
// aquecimento passou a ter 60 s e carga intermediária, idêntico para A e B.
//
// Modelo fechado sem "think time": cada VU dispara a próxima requisição assim que
// recebe a resposta anterior, de modo que a carga é limitada apenas pelo número de VUs.
// =============================================================================
import http from 'k6/http';
import { check } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const EXPERIMENT = (__ENV.EXPERIMENT || 'A').toUpperCase();

const PROFILES = {
    A: { vus: 10, duration: '1m' },
    B: { vus: 30, duration: '1m' },
    WARMUP: { vus: 20, duration: '60s' },
};
const profile = PROFILES[EXPERIMENT];
if (!profile) {
    throw new Error(`EXPERIMENT inválido: ${EXPERIMENT}. Use A, B ou WARMUP.`);
}

export const options = {
    scenarios: {
        availability: {
            executor: 'constant-vus',
            vus: profile.vus,
            duration: profile.duration,
            gracefulStop: '10s',
        },
    },
    summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

// Faixa de dias semeada por seed-perf-data.sql. O primeiro dia (START_DATE, aaaa-mm-dd) é calculado
// pelos scripts run-experiment.* como CURRENT_DATE + 30 e passado ao seed e ao k6, de modo que
// todos os dias consultados estejam no futuro, qualquer que seja a data de execução.
const START_DATE = __ENV.START_DATE || '';
if (!/^\d{4}-\d{2}-\d{2}$/.test(START_DATE)) {
    throw new Error('START_DATE (aaaa-mm-dd) é obrigatório e deve ser o primeiro dia semeado. Use perf/run-experiment.ps1 ou .sh.');
}
const FIRST_DAY_UTC = Date.parse(`${START_DATE}T00:00:00Z`);
const SEEDED_DAYS = 365;
const SERVICE_IDS = [1, 2, 3];
const DAY_MS = 24 * 60 * 60 * 1000;

export default function () {
    // Escolha pseudoaleatória e DETERMINÍSTICA de serviço e data por (VU, iteração):
    // as execuções percorrem a mesma sequência de consultas, sem depender de Math.random().
    const seed = __VU * 7919 + __ITER * 104729;
    const serviceId = SERVICE_IDS[seed % SERVICE_IDS.length];
    const date = new Date(FIRST_DAY_UTC + (seed % SEEDED_DAYS) * DAY_MS).toISOString().slice(0, 10);

    const res = http.get(`${BASE_URL}/appointments/availability?serviceId=${serviceId}&date=${date}`, {
        tags: { name: 'GET /appointments/availability' },
    });

    check(res, {
        'status é 200': (r) => r.status === 200,
        'corpo contém a lista de horários': (r) => r.status === 200 && Array.isArray(r.json('slots')),
    });
}

export function handleSummary(data) {
    const metrics = data.metrics;
    const duration = metrics.http_req_duration.values;
    const result = {
        experimento: EXPERIMENT,
        endpoint: 'GET /appointments/availability',
        primeiroDiaSemeado: START_DATE,
        usuariosVirtuais: profile.vus,
        duracao: profile.duration,
        totalRequisicoes: metrics.http_reqs.values.count,
        tempoMedioMs: round(duration.avg),
        medianaMs: round(duration.med),
        p90Ms: round(duration['p(90)']),
        p95Ms: round(duration['p(95)']),
        p99Ms: round(duration['p(99)']),
        maximoMs: round(duration.max),
        requisicoesPorSegundo: round(metrics.http_reqs.values.rate),
        taxaDeErros: metrics.http_req_failed.values.rate,
        checksAprovados: metrics.checks.values.rate,
        executadoEm: new Date().toISOString(),
    };

    const text = [
        '',
        `===== Experimento ${EXPERIMENT}: ${profile.vus} VUs por ${profile.duration} =====`,
        `Dias consultados ....... ${SEEDED_DAYS} a partir de ${START_DATE}`,
        `Requisições ............ ${result.totalRequisicoes}`,
        `Tempo médio ............ ${result.tempoMedioMs} ms`,
        `Mediana ................ ${result.medianaMs} ms`,
        `p90 / p95 / p99 ........ ${result.p90Ms} / ${result.p95Ms} / ${result.p99Ms} ms`,
        `Máximo ................. ${result.maximoMs} ms`,
        `Requisições/s (RPS) .... ${result.requisicoesPorSegundo}`,
        `Taxa de erros .......... ${(result.taxaDeErros * 100).toFixed(2)} %`,
        `Checks aprovados ....... ${(result.checksAprovados * 100).toFixed(2)} %`,
        '',
    ].join('\n');

    if (EXPERIMENT === 'WARMUP') {
        return { stdout: text };
    }
    const stamp = result.executadoEm.replace(/[:.]/g, '-');
    const base = `results/experimento-${EXPERIMENT}-${stamp}`;
    return {
        stdout: text,
        [`${base}-resumo.json`]: JSON.stringify(result, null, 2),
        [`${base}-k6-completo.json`]: JSON.stringify(data, null, 2),
    };
}

function round(value) {
    return Math.round(value * 100) / 100;
}
