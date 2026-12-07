#!/usr/bin/env python
"""Gera backend/src/main/resources/db/changelog/changes/900-seed-catalog.sql a partir de docs/semente-clinica.json.

Uso (a partir da raiz do repositório ou de backend/):
    PYTHONUTF8=1 python backend/scripts/gerar_seed_catalogo.py

Determinístico: mesma semente, mesma saída byte a byte (UTF-8, LF, sem data/hora, sem UUIDs fixos; as
linhas usam gen_random_uuid() e referenciam outras por `code`). O SQL gerado é o artefato versionado;
uma nova versão da semente entra como novo arquivo (901-...), nunca editando o 900.
Mapeamentos e lacunas estão documentados em docs/modelo-dados.md §3.4 e no backend/README.md.
"""
from __future__ import annotations

import json
import re
import sys
import unicodedata
from pathlib import Path

RAIZ = Path(__file__).resolve().parents[2]
ENTRADA = RAIZ / "docs" / "semente-clinica.json"
SAIDA = RAIZ / "backend" / "src" / "main" / "resources" / "db" / "changelog" / "changes" / "900-seed-catalog.sql"

# Unidades da semente -> unidades SI do modelo (modelo-dados §2.6). Qualquer outra aborta a geração.
UNIDADES = {"°C": "degC", "%": "percent", "bpm": "bpm", "mpm": "mpm", "mmHg": "mmHg", "s": "s", "cm": "cm", "kg": "kg"}
# Alimentos: food.default_unit só aceita g, kg e mL. Conversões sem perda de sentido; o resto é registrado como lacuna.
UNIDADES_ALIMENTO = {"g": "g", "kg": "kg", "mL": "mL", "L": "mL"}
PLURAIS = {
    "DOG": "cães", "CAT": "gatos", "RABBIT": "coelhos", "BIRD": "aves", "EQUINE": "equinos",
    "BOVINE": "bovinos", "OVINE": "ovinos", "CAPRINE": "caprinos", "SWINE": "suínos",
}
ENTIDADE_COMPLETUDE = {
    "animal": "ANIMAL", "attendance": "ENCOUNTER", "anamnesis": "ANAMNESIS",
    "measurement": "MEASUREMENT", "vaccination": "VACCINATION",
}


def slug(texto: str) -> str:
    sem_acento = unicodedata.normalize("NFKD", texto).encode("ascii", "ignore").decode("ascii")
    s = re.sub(r"[^A-Za-z0-9]+", "_", sem_acento).strip("_").upper()
    return s[:60]


def lit(v) -> str:
    """Literal SQL de um valor Python (None, bool, número, texto)."""
    if v is None:
        return "NULL"
    if isinstance(v, bool):
        return "true" if v else "false"
    if isinstance(v, (int, float)):
        return repr(v)
    texto = str(v)
    if "--" in texto or "/*" in texto:
        raise SystemExit(f"Texto com marcador de comentário SQL, o Liquibase poderia truncar: {texto!r}")
    return "'" + texto.replace("'", "''") + "'"


def jsonb(v) -> str:
    if v is None:
        return "NULL"
    return "CAST(" + lit(json.dumps(v, ensure_ascii=False)) + " AS jsonb)"


def sub(tabela: str, codigo: str) -> str:
    return f"(SELECT id FROM {tabela} WHERE code = {lit(codigo)})"


def unidade(u: str) -> str:
    if u not in UNIDADES:
        raise SystemExit(f"Unidade desconhecida na semente: {u!r}")
    return UNIDADES[u]


class Gerador:
    def __init__(self, semente: dict):
        self.d = semente
        self.out: list[str] = []
        self.n = 0
        self.lacunas: list[str] = []
        self.especie_nome = {s["code"]: s["name"] for s in semente["species"]}

    def changeset(self, titulo: str):
        self.n += 1
        self.out.append("")
        self.out.append(f"--changeset petlives:900-seed-catalog-{self.n}")
        self.out.append(f"-- {titulo}")

    def insert(self, tabela: str, colunas: list[str], valores: list[str]):
        cols = ", ".join(["id", "source_device", *colunas])
        vals = ", ".join(["gen_random_uuid()", "'SYSTEM'", *valores])
        self.out.append(f"INSERT INTO {tabela} ({cols}) VALUES ({vals}) ON CONFLICT DO NOTHING;")

    def validado(self, item: dict) -> tuple[list[str], list[str]]:
        return ["validated", "source"], [lit(bool(item.get("validated", False))), lit(item["source"])]

    # ----------------------------------------------------------------- tabelas
    def especies(self):
        self.changeset("species (semente: species)")
        for i, s in enumerate(self.d["species"], start=1):
            vc, vv = self.validado(s)
            self.insert(
                "species",
                ["code", "active", "name", "name_plural", "scientific_name", "bcs_scale_code", "neonate_max_days",
                 "young_max_days", "uses_size_class", "size_class_rule", "vaccine_alert_lead_days", "bp_alerts_enabled",
                 "display_order", *vc],
                [lit(s["code"]), "true", lit(s["name"]), lit(PLURAIS[s["code"]]), lit(s["scientificName"]),
                 lit(s["bcsScaleCode"]), lit(s["neonateMaxDays"]), lit(s["youngMaxDays"]), lit(s["usesSizeClass"]),
                 jsonb(s["sizeClassRule"]), lit(s["vaccineAlertLeadDays"]), lit(s["bpAlertsEnabled"]), str(i), *vv],
            )

    def codigos_racas(self) -> dict[tuple[str, str], str]:
        codigos: dict[tuple[str, str], str] = {}
        usados: set[tuple[str, str]] = set()
        for b in self.d["breeds"]:
            base = "SRD" if b["name"].lower().startswith("sem raça definida") else slug(b["name"])
            codigo, k = base, 2
            while (b["speciesCode"], codigo) in usados:
                codigo, k = f"{base}_{k}", k + 1
            usados.add((b["speciesCode"], codigo))
            codigos[(b["speciesCode"], b["name"])] = codigo
        return codigos

    def racas(self):
        self.changeset("breed (semente: breeds)")
        for b in self.d["breeds"]:
            vc, vv = self.validado(b)
            codigo = self.cod_raca[(b["speciesCode"], b["name"])]
            self.insert(
                "breed",
                ["code", "active", "species_id", "name", "brachycephalic", "adult_weight_min_kg", "adult_weight_max_kg", *vc],
                [lit(codigo), "true", sub("species", b["speciesCode"]), lit(b["name"]), lit(b["brachycephalic"]),
                 lit(b["adultWeightMinKg"]), lit(b["adultWeightMaxKg"]), *vv],
            )

    def sub_raca(self, especie: str, nome: str) -> str:
        codigo = self.cod_raca[(especie, nome)]
        return f"(SELECT b.id FROM breed b JOIN species s ON s.id = b.species_id WHERE s.code = {lit(especie)} AND b.code = {lit(codigo)})"

    def vacinas(self):
        self.changeset("vaccine e vaccine_dose_protocol (semente: vaccines)")
        for v in self.d["vaccines"]:
            vc, vv = self.validado(v)
            self.insert(
                "vaccine",
                ["code", "active", "name", "species_id", "core", "generates_schedule", "booster_interval_days",
                 "withdrawal_note", "notes", *vc],
                [lit(v["code"]), lit(v["active"]), lit(v["name"]), sub("species", v["speciesCode"]), lit(v["core"]),
                 lit(v["generatesSchedule"]), lit(v["boosterIntervalDays"]), lit(v["withdrawalNote"]), lit(v["notes"]), *vv],
            )
            for n, dose in enumerate(v["doses"], start=1):
                self.insert(
                    "vaccine_dose_protocol",
                    ["code", "active", "vaccine_id", "dose_number", "label", "age_weeks", "interval_days_from_previous"],
                    [lit(f"{v['code']}-D{n}"), lit(v["active"]), sub("vaccine", v["code"]), str(n), lit(dose["label"]),
                     lit(dose["ageWeeks"]), lit(dose["intervalDaysFromPrevious"])],
                )

    def faixas(self):
        self.changeset("reference_range (semente: referenceRanges)")
        usados: set[str] = set()
        for r in self.d["referenceRanges"]:
            partes = ["REF", r["speciesCode"], r["quantity"], r["ageGroup"]]
            if r["sizeClass"]:
                partes.append(r["sizeClass"])
            if r["temperatureRoute"]:
                partes.append(r["temperatureRoute"])
            codigo = "-".join(partes)
            if codigo in usados:
                raise SystemExit(f"Código de faixa duplicado: {codigo}")
            usados.add(codigo)
            vc, vv = self.validado(r)
            self.insert(
                "reference_range",
                ["code", "active", "rule_version", "species_id", "age_group", "size_class", "temperature_route",
                 "quantity", "min_value", "max_value", "unit", *vc],
                [lit(codigo), "true", "1", sub("species", r["speciesCode"]), lit(r["ageGroup"]), lit(r["sizeClass"]),
                 lit(r["temperatureRoute"]), lit(r["quantity"]), lit(r["min"]), lit(r["max"]), lit(unidade(r["unit"])), *vv],
            )

    def limites(self):
        self.changeset("hard_limit (semente: hardLimits)")
        usados: set[str] = set()
        for h in self.d["hardLimits"]:
            codigo = f"HL-{h['quantity']}-{h['speciesCode'] or 'ALL'}"
            if codigo in usados:
                raise SystemExit(f"Código de limite duplicado: {codigo}")
            usados.add(codigo)
            vc, vv = self.validado(h)
            especie = sub("species", h["speciesCode"]) if h["speciesCode"] else "NULL"
            self.insert(
                "hard_limit",
                ["code", "active", "rule_version", "species_id", "quantity", "min_value", "min_exclusive", "max_value",
                 "unit", *vc],
                [lit(codigo), "true", "1", especie, lit(h["quantity"]), lit(h["min"]), lit(h["minExclusive"]),
                 lit(h["max"]), lit(unidade(h["unit"])), *vv],
            )

    def regras(self):
        self.changeset("alert_rule (semente: alertRules)")
        for r in self.d["alertRules"]:
            vc, vv = self.validado(r)
            especie = sub("species", r["speciesCode"]) if r["speciesCode"] else "NULL"
            self.insert(
                "alert_rule",
                ["code", "active", "rule_version", "name", "type", "severity", "species_id", "quantity", "params",
                 "description", *vc],
                [lit(r["code"]), "true", lit(r["version"]), lit(r["name"]), lit(r["type"]), lit(r["severity"]), especie,
                 lit(r["quantity"]), jsonb(r["params"]), lit(r["description"]), *vv],
            )

    def escalas(self):
        self.changeset("bcs_scale (semente: bcsScales)")
        for b in self.d["bcsScales"]:
            vc, vv = self.validado(b)
            self.insert(
                "bcs_scale",
                ["code", "active", "rule_version", "species_id", "aptitude", "name", "min_score", "max_score", "step",
                 "ideal_min", "ideal_max", "low_warning", "low_critical", "high_warning", "high_critical", *vc],
                [lit(b["code"]), "true", "1", sub("species", b["speciesCode"]), lit(b["aptitude"]), lit(b["name"]),
                 lit(b["min"]), lit(b["max"]), lit(b["step"]), lit(b["idealMin"]), lit(b["idealMax"]),
                 lit(b.get("lowWarning")), lit(b.get("lowCritical")), lit(b.get("highWarning")),
                 lit(b.get("highCritical")), *vv],
            )

    def gestacao(self):
        self.changeset("gestation_reference (semente: gestation)")
        for g in self.d["gestation"]:
            codigo = f"GEST-{g['speciesCode']}" + (f"-{slug(g['breedName'])}" if g["breedName"] else "")
            vc, vv = self.validado(g)
            raca = self.sub_raca(g["speciesCode"], g["breedName"]) if g["breedName"] else "NULL"
            self.insert(
                "gestation_reference",
                ["code", "active", "rule_version", "species_id", "breed_id", "mean_days", "min_days", "max_days",
                 "alert_days_before", "overdue_after_days", "postpartum_days", "notes", *vc],
                [lit(codigo), "true", "1", sub("species", g["speciesCode"]), raca, lit(g["days"]), lit(g["rangeMin"]),
                 lit(g["rangeMax"]), lit(g["alertDaysBefore"]), lit(g["overdueAfterDays"]), "NULL", lit(g["notes"]), *vv],
            )

    def medidas(self):
        self.changeset("body_measurement_type (semente: bodyMeasurements)")
        for m in self.d["bodyMeasurements"]:
            self.insert(
                "body_measurement_type",
                ["code", "active", "species_id", "name", "unit", "notes", "validated"],
                [lit(m["code"]), "true", sub("species", m["speciesCode"]), lit(m["name"]), lit(unidade(m["unit"])),
                 lit(m["notes"]), lit(bool(m["validated"]))],
            )

    def formulas(self):
        self.changeset("weight_formula (semente: weightFormulas)")
        for w in self.d["weightFormulas"]:
            vc, vv = self.validado(w)
            self.insert(
                "weight_formula",
                ["code", "active", "rule_version", "species_id", "expression", "unit", "applicability",
                 "expected_error_percent", *vc],
                [lit(w["code"]), "true", "1", sub("species", w["speciesCode"]), lit(w["expression"]),
                 lit(unidade(w["unit"])), lit(w["applicability"]), lit(w["expectedErrorPercent"]), *vv],
            )

    def predisposicoes(self):
        self.changeset("breed_predisposition (semente: breedPredispositions)")
        contador: dict[tuple[str, str], int] = {}
        for p in self.d["breedPredispositions"]:
            chave = (p["speciesCode"], p["breed"])
            contador[chave] = contador.get(chave, 0) + 1
            codigo = f"PRED-{p['speciesCode']}-{slug(p['breed'])}-{contador[chave]}"[:60]
            vc, vv = self.validado(p)
            self.insert(
                "breed_predisposition",
                ["code", "active", "rule_version", "breed_id", "condition", "related_quantity", "alert_rule_code", *vc],
                [lit(codigo), "true", "1", self.sub_raca(p["speciesCode"], p["breed"]), lit(p["condition"]),
                 lit(p["relatedQuantity"]), lit(p["alertRuleCode"]), *vv],
            )

    def anamnese(self):
        self.changeset("anamnesis_template (semente: anamnesis)")
        a = self.d["anamnesis"]
        vc, vv = self.validado(a)
        self.insert(
            "anamnesis_template",
            ["code", "active", "rule_version", "species_id", "sections", *vc],
            [lit("ANAMNESIS-DEFAULT"), "true", lit(a["version"]), "NULL", jsonb(a["sections"]), *vv],
        )

    def ambiente(self):
        self.changeset("environment_checklist_item e clinical_setting (semente: environmentChecklist)")
        amb = self.d["environmentChecklist"]
        for i, item in enumerate(amb["items"], start=1):
            self.insert(
                "environment_checklist_item",
                ["code", "active", "group_label", "label", "critical", "display_order", "validated"],
                [lit(item["code"]), "true", lit(item["group"]), lit(item["label"]), lit(item["critical"]), str(i),
                 lit(bool(item["validated"]))],
            )
        indice = amb["index"]
        fonte = indice["source"]
        self.insert(
            "clinical_setting",
            ["code", "active", "rule_version", "value", "description", "validated", "source"],
            [lit("ENVIRONMENT_SCALE"), "true", "1", jsonb(amb["scale"]), lit("Escala de avaliação do checklist ambiental"),
             "false", lit(fonte)],
        )
        self.insert(
            "clinical_setting",
            ["code", "active", "rule_version", "value", "description", "validated", "source"],
            [lit("ENVIRONMENT_INDEX"), "true", "1",
             jsonb({"bands": indice["bands"], "minimumItemsForIndex": indice["minimumItemsForIndex"]}),
             lit(indice["formula"]), "false", lit(fonte)],
        )

    def descarte(self):
        self.changeset("dismiss_reason (semente: dismissReasons)")
        for i, texto in enumerate(self.d["dismissReasons"], start=1):
            self.insert(
                "dismiss_reason",
                ["code", "active", "label", "requires_note", "display_order"],
                [lit(f"DR-{i:02d}"), "true", lit(texto), lit(texto.startswith("Outro")), str(i)],
            )

    def hidratacao(self):
        self.changeset("hydration_reference (semente: hydrationTable)")
        for i, h in enumerate(sorted(self.d["hydrationTable"], key=lambda x: x["minPercent"]), start=1):
            vc, vv = self.validado(h)
            self.insert(
                "hydration_reference",
                ["code", "active", "rule_version", "min_percent", "max_percent", "signs", "rule", *vc],
                [lit(f"HYD-{i:02d}"), "true", "1", lit(h["minPercent"]), lit(h["maxPercent"]), lit(h["signs"]),
                 jsonb(h["rule"]), *vv],
            )

    def completude(self):
        self.changeset("completeness_field (semente: completenessFields)")
        for i, texto in enumerate(self.d["completenessFields"], start=1):
            caminho = texto.split(" ", 1)[0]
            prefixo = caminho.split(".", 1)[0]
            if prefixo not in ENTIDADE_COMPLETUDE:
                raise SystemExit(f"Prefixo de completude desconhecido: {texto!r}")
            self.insert(
                "completeness_field",
                ["code", "active", "entity", "field_path", "label", "weight"],
                [lit(f"CF-{i:02d}"), "true", lit(ENTIDADE_COMPLETUDE[prefixo]), lit(caminho), lit(texto), "1"],
            )

    def alimentos(self):
        self.changeset("food (semente: foods)")
        usados: set[str] = set()
        for f in self.d["foods"]:
            if f["unit"] not in UNIDADES_ALIMENTO:
                self.lacunas.append(f"food '{f['name']}' (unidade '{f['unit']}') não carregado: food.default_unit só aceita g, kg, mL")
                continue
            codigo = slug(f["name"])
            if codigo in usados:
                raise SystemExit(f"Código de alimento duplicado: {codigo}")
            usados.add(codigo)
            if f["unit"] != UNIDADES_ALIMENTO[f["unit"]]:
                self.lacunas.append(f"food '{f['name']}': unidade '{f['unit']}' convertida para '{UNIDADES_ALIMENTO[f['unit']]}'")
            self.insert(
                "food",
                ["code", "active", "name", "default_unit", "category", "species_id"],
                [lit(codigo), "true", lit(f["name"]), lit(UNIDADES_ALIMENTO[f["unit"]]), "NULL", "NULL"],
            )

    def versao(self):
        self.changeset("catalog_version.seed_version")
        # Cada INSERT dispara o gatilho de versão; a carga inteira conta como uma única mudança (versão 2).
        self.out.append(f"UPDATE catalog_version SET seed_version = {lit(self.d['meta']['version'])}, current_version = 2 WHERE id = 1;")

    def gerar(self) -> str:
        self.cod_raca = self.codigos_racas()
        self.out = [
            "--liquibase formatted sql",
            "",
            f"-- GERADO por backend/scripts/gerar_seed_catalogo.py a partir de docs/semente-clinica.json v{self.d['meta']['version']}.",
            "-- Não editar à mão: altere a semente e gere um novo arquivo (901-...). Todas as linhas entram com validated=false.",
            "-- Linhas referenciam outras por code (nunca por UUID fixo). INSERT ... ON CONFLICT DO NOTHING.",
        ]
        self.especies()
        self.racas()
        self.vacinas()
        self.faixas()
        self.limites()
        self.regras()
        self.escalas()
        self.gestacao()
        self.medidas()
        self.formulas()
        self.predisposicoes()
        self.anamnese()
        self.ambiente()
        self.descarte()
        self.hidratacao()
        self.completude()
        self.alimentos()
        self.versao()
        if self.lacunas:
            self.out.append("")
            self.out.append("-- Lacunas da carga (ver backend/README.md):")
            self.out.extend(f"--   {l}" for l in self.lacunas)
        return "\n".join(self.out) + "\n"


def main() -> int:
    semente = json.loads(ENTRADA.read_text(encoding="utf-8"))
    gerador = Gerador(semente)
    texto = gerador.gerar()
    SAIDA.parent.mkdir(parents=True, exist_ok=True)
    with open(SAIDA, "w", encoding="utf-8", newline="\n") as f:
        f.write(texto)
    for lacuna in gerador.lacunas:
        print("LACUNA:", lacuna, file=sys.stderr)
    print(f"Gerado {SAIDA.relative_to(RAIZ)} ({len(texto.splitlines())} linhas)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
