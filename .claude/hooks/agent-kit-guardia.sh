#!/bin/sh
# agent-kit:guardia — archivo del kit. No lo edites: se reemplaza al actualizar el kit.
#
# Hook PreToolUse de Claude Code. Bloquea lo que el agente no decide: saltear o forzar un push,
# mergear, cambiar la protección de la rama y desarmar los controles. Lo llama
# .claude/settings.json antes de cada comando de consola y de cada edición de archivo.
#
# Es una barrera contra el atajo, no contra un agente que quiera engañarla: un comando escondido
# en un script la pasa. Lo que no pase por acá lo frenan el gate y la protección de GitHub.
#
# Recibe por la entrada el pedido en JSON. Sale con 2 para bloquear; el motivo va al agente.
# Las barras invertidas (rutas de Windows, escapes de JSON) pasan a ser barras comunes.
entrada=$(cat | tr '\n\r' '  ' | tr '\134' '/' | sed 's|//*|/|g')

bloquear() {
  # Cada bloqueo queda anotado junto al registro del gate, para medir qué atajos intenta el
  # agente. Si no se puede anotar (fuera de un repo, sin permisos), se bloquea igual y en silencio.
  (
    cd "${CLAUDE_PROJECT_DIR:-.}" || exit 0
    dir=${GATE_DIR_REGISTRO:-$(git rev-parse --path-format=absolute --git-common-dir 2>/dev/null)/agent-kit}
    [ "$dir" != /agent-kit ] || exit 0
    mkdir -p "$dir" || exit 0
    archivo=$dir/guardia-bloqueos.tsv
    [ -f "$archivo" ] || printf 'fecha\trama\tmotivo\n' > "$archivo"
    printf '%s\t%s\t%s\n' "$(date +%Y-%m-%dT%H:%M:%S%z)" \
      "$(git symbolic-ref --short -q HEAD 2>/dev/null || echo -)" "$1" >> "$archivo"
  ) >/dev/null 2>&1 || true
  echo "agent-kit: bloqueado. $1 Eso lo decide la persona: avisale y seguí con lo demás." >&2
  exit 2
}
tiene() { printf '%s' "$entrada" | grep -Eq -- "$1"; }

case $entrada in
  *'"tool_name":"Bash"'*|*'"tool_name": "Bash"'*|*'"tool_name":"PowerShell"'*|*'"tool_name": "PowerShell"'*)
    # s: un tramo de comando, sin saltar a otro comando encadenado.
    s='[^|;&]*'
    if tiene "git${s}push${s}--no-verify"; then
      bloquear "No se saltea el hook de pre-push. Si el gate está rojo, se arregla el código."
    fi
    if tiene "git${s}push${s}(--force|--mirror| -[a-zA-Z]*f[a-zA-Z]*([^a-zA-Z-]|\$)| \+[^ ])"; then
      bloquear "No se fuerza un push. Si la rama quedó atrás, traé la rama principal con un merge."
    fi
    if tiene "gh${s} pr +merge([^a-zA-Z-]|\$)" || tiene "gh${s} api${s}/merge([^a-zA-Z-]|\$)"; then
      bloquear "El merge de un pull request no lo hace el agente."
    fi
    if tiene "gh${s} api${s}(rulesets|/protection)" \
        && tiene "gh${s} api${s}(-X|--method|--input| -[fF] |--field|--raw-field)"; then
      bloquear "No se cambia la protección de la rama."
    fi
    if tiene 'core\.hooksPath|\.git/hooks|\.claude/settings|agent-kit-guardia|disableAllHooks'; then
      bloquear "No se tocan los hooks ni la configuración que los carga."
    fi
    ;;
  *)
    if tiene '"file_path" *: *"[^"]*(\.claude/settings[^"/]*\.json|\.claude/hooks/agent-kit-guardia\.sh|\.git/hooks/[^"]*)"'; then
      bloquear "No se editan los hooks ni la configuración que los carga."
    fi
    ;;
esac
exit 0
