const byId = (id) => document.getElementById(id);
const storageKey = 'aula11.simulacro.v1';
const letters = 'ABCD';
const icons = { book: '▤', math: '∑', people: '♧', science: '⚛', globe: '◎' };
const ranges = areas.map((_, area) => {
  const first = preguntas.findIndex((question) => question.area === area);
  const last = preguntas.findLastIndex((question) => question.area === area);
  return { first, last };
});

function newAttempt() {
  return {
    index: 0,
    answers: preguntas.map(() => null),
    flagged: preguntas.map(() => false),
    startedAt: Date.now(),
    finishedAt: null,
  };
}

function loadAttempt() {
  try {
    const saved = JSON.parse(localStorage.getItem(storageKey));
    if (saved && Number.isInteger(saved.index) && preguntas[saved.index]
        && saved.answers?.length === preguntas.length && saved.flagged?.length === preguntas.length
        && Number.isFinite(saved.startedAt)
        && (saved.finishedAt === null || Number.isFinite(saved.finishedAt))) {
      return saved;
    }
  } catch {
    // Storage may be unavailable when the browser blocks local data.
  }
  return newAttempt();
}

let attempt = loadAttempt();
let dialogAction;

function saveAttempt() {
  try {
    localStorage.setItem(storageKey, JSON.stringify(attempt));
  } catch {
    byId('save-status').textContent = 'El navegador no permite guardar este intento.';
  }
}

function updateClock() {
  const elapsed = Math.max(0, Math.floor(((attempt.finishedAt ?? Date.now()) - attempt.startedAt) / 1000));
  const hours = Math.floor(elapsed / 3600);
  const minutes = Math.floor(elapsed / 60) % 60;
  const seconds = elapsed % 60;
  byId('timer').textContent = [hours || null, minutes, seconds]
    .filter((part) => part !== null).map((part) => String(part).padStart(2, '0')).join(':');
}

function updateNavigator() {
  const answered = attempt.answers.filter((answer) => answer !== null).length;
  const area = preguntas[attempt.index].area;
  const { first, last } = ranges[area];
  byId('percent').textContent = `${Math.round(answered / preguntas.length * 100)}%`;
  byId('progress').value = answered;
  byId('count').textContent = `${answered} de ${preguntas.length} respondidas`;
  byId('range').textContent = `${first + 1}–${last + 1}`;
  byId('palette').innerHTML = preguntas.slice(first, last + 1).map((_, offset) => {
    const index = first + offset;
    const complete = attempt.answers[index] !== null;
    const marked = attempt.flagged[index];
    return `<button type="button" class="number ${complete ? 'answered' : ''} ${marked ? 'flagged' : ''}"
      data-index="${index}" aria-current="${index === attempt.index ? 'step' : 'false'}"
      aria-label="Pregunta ${index + 1}, ${complete ? 'respondida' : 'sin responder'}${marked ? ', marcada' : ''}">${index + 1}</button>`;
  }).join('');
}

function showQuestion(focus = false) {
  const { index } = attempt;
  const question = preguntas[index];
  const language = question.area === 4 ? 'en' : 'es';
  for (const tab of byId('areas').children) {
    tab.setAttribute('aria-pressed', Number(tab.dataset.area) === question.area);
  }
  byId('question').innerHTML = `
    <div class="question-top">
      <span class="question-number">Pregunta ${index + 1} de ${preguntas.length}</span>
      <button type="button" class="flag-button" id="flag" aria-pressed="${attempt.flagged[index]}">
        <span class="flag-symbol" aria-hidden="true">⚑</span> Marcar para revisar
      </button>
    </div>
    ${question.texto ? `<div class="passage"><strong>Texto de referencia</strong><p lang="${language}">${question.texto}</p></div>` : ''}
    <h2 id="prompt" class="prompt" tabindex="-1" lang="${language}">${question.enunciado}</h2>
    <div class="options" role="radiogroup" aria-labelledby="prompt">
      ${question.opciones.map((option, optionIndex) => `
        <label class="option">
          <input type="radio" name="answer" value="${optionIndex}" ${attempt.answers[index] === optionIndex ? 'checked' : ''}>
          <span class="letter">${letters[optionIndex]}</span><span lang="${language}">${option}</span>
        </label>`).join('')}
    </div>
    <div class="question-actions">
      <button type="button" class="button button-neutral" id="previous" ${index === 0 ? 'disabled' : ''}><span aria-hidden="true">←</span> Anterior</button>
      <button type="button" class="button button-primary" id="next">
        ${index === preguntas.length - 1 ? 'Revisar y finalizar' : 'Siguiente'} <span aria-hidden="true">→</span>
      </button>
    </div>`;
  updateNavigator();
  if (focus) {
    const prompt = byId('prompt');
    const box = prompt.getBoundingClientRect();
    if (box.top < 0 || box.bottom > window.innerHeight) {
      byId('question').scrollIntoView({ block: 'start' });
    }
    prompt.focus({ preventScroll: true });
  }
}

function goTo(index) {
  if (!preguntas[index]) return;
  attempt.index = index;
  saveAttempt();
  showQuestion(true);
}

function isCorrect(question, index) {
  return attempt.answers[index] === question.correcta;
}

function showReview() {
  const filter = byId('filter-status').value;
  const area = byId('filter-area').value;
  const fragments = preguntas.map((question, index) => {
    const answer = attempt.answers[index];
    const status = answer === null ? 'blank' : isCorrect(question, index) ? 'right' : 'wrong';
    if ((filter !== 'all' && filter !== status) || (area !== 'all' && Number(area) !== question.area)) return '';
    const label = { blank: 'Sin responder', right: 'Correcta', wrong: 'Incorrecta' }[status];
    const language = question.area === 4 ? 'en' : 'es';
    return `<details class="review-item">
      <summary><span>${index + 1} · ${label} ·</span> <b lang="${language}">${question.enunciado}</b></summary>
      ${question.texto ? `<p lang="${language}">${question.texto}</p>` : ''}
      <p><strong>Tu respuesta</strong> — ${answer === null ? 'Sin responder' : `${letters[answer]}. <span lang="${language}">${question.opciones[answer]}</span>`}</p>
      <p><strong>Respuesta correcta</strong> — ${letters[question.correcta]}. <span lang="${language}">${question.opciones[question.correcta]}</span></p>
      <p lang="${language}">${question.explicacion}</p>
    </details>`;
  });
  byId('review-list').innerHTML = fragments.join('') || '<p>No hay preguntas que coincidan con estos filtros.</p>';
}

function showResults(focus = false) {
  byId('exam').hidden = true;
  byId('finish').hidden = true;
  byId('results').hidden = false;
  const correct = preguntas.filter(isCorrect).length;
  const blank = attempt.answers.filter((answer) => answer === null).length;
  const wrong = preguntas.length - correct - blank;
  byId('results').innerHTML = `
    <h2 id="result-title" tabindex="-1">Resultados del simulacro</h2>
    <p class="score">${correct} de ${preguntas.length} respuestas correctas</p>
    <p class="result-counts">${wrong} incorrectas · ${blank} sin responder</p>
    <div class="breakdown">${areas.map(({ nombre }, area) => {
      const { first, last } = ranges[area];
      const total = last - first + 1;
      const score = preguntas.slice(first, last + 1)
        .filter((question, offset) => isCorrect(question, first + offset)).length;
      return `<div class="area-score"><span>${nombre}</span><strong>${score} / ${total}</strong>
        <progress value="${score}" max="${total}" aria-label="Aciertos en ${nombre}"></progress></div>`;
    }).join('')}</div>
    <div class="review-bar">
      <h3>Revisión de respuestas</h3>
      <div class="review-controls">
        <select id="filter-status" aria-label="Filtrar por resultado">
          <option value="all">Todos los resultados</option><option value="wrong">Incorrectas</option>
          <option value="blank">Sin responder</option><option value="right">Correctas</option>
        </select>
        <select id="filter-area" aria-label="Filtrar por área">
          <option value="all">Todas las áreas</option>
          ${areas.map(({ nombre }, area) => `<option value="${area}">${nombre}</option>`).join('')}
        </select>
        <button type="button" class="button button-neutral" id="restart">Nuevo intento</button>
      </div>
    </div>
    <div id="review-list" class="review-list"></div>`;
  showReview();
  updateClock();
  if (focus) byId('result-title').focus();
}

function askConfirmation(action) {
  dialogAction = action;
  const finishing = action === 'finish';
  const blank = attempt.answers.filter((answer) => answer === null).length;
  byId('dialog-title').textContent = finishing ? '¿Finalizar el simulacro?' : '¿Empezar un nuevo intento?';
  byId('dialog-copy').textContent = finishing
    ? `${blank === 1 ? 'Queda 1 pregunta sin responder. ' : blank ? `Quedan ${blank} preguntas sin responder. ` : ''}Al finalizar verás tu puntaje y podrás revisar las respuestas.`
    : 'El nuevo intento reemplazará las respuestas y los resultados guardados.';
  byId('dialog-confirm').textContent = finishing ? 'Ver resultados' : 'Empezar';
  byId('confirm-dialog').returnValue = '';
  byId('confirm-dialog').showModal();
}

byId('areas').innerHTML = areas.map(({ nombre, icono, color }, area) =>
  `<button type="button" class="area-tab" data-area="${area}">
    <span class="area-icon ${color}" aria-hidden="true">${icons[icono]}</span>${nombre}</button>`,
).join('');

byId('areas').addEventListener('click', (event) => {
  const tab = event.target.closest('[data-area]');
  if (tab) goTo(ranges[Number(tab.dataset.area)].first);
});
byId('palette').addEventListener('click', (event) => {
  const button = event.target.closest('[data-index]');
  if (button) goTo(Number(button.dataset.index));
});
byId('question').addEventListener('change', (event) => {
  if (event.target.name !== 'answer') return;
  attempt.answers[attempt.index] = Number(event.target.value);
  saveAttempt();
  updateNavigator();
});
byId('question').addEventListener('click', (event) => {
  const button = event.target.closest('button');
  if (!button) return;
  if (button.id === 'previous') goTo(attempt.index - 1);
  if (button.id === 'next') {
    if (attempt.index === preguntas.length - 1) askConfirmation('finish');
    else goTo(attempt.index + 1);
  }
  if (button.id === 'flag') {
    attempt.flagged[attempt.index] = !attempt.flagged[attempt.index];
    button.setAttribute('aria-pressed', attempt.flagged[attempt.index]);
    saveAttempt();
    updateNavigator();
  }
});
byId('finish').addEventListener('click', () => askConfirmation('finish'));
byId('results').addEventListener('click', (event) => {
  if (event.target.id === 'restart') askConfirmation('restart');
});
byId('results').addEventListener('change', (event) => {
  if (event.target.matches('select')) showReview();
});
byId('confirm-dialog').addEventListener('close', (event) => {
  if (event.target.returnValue !== 'confirm') return;
  if (dialogAction === 'finish') {
    attempt.finishedAt = Date.now();
    saveAttempt();
    showResults(true);
  } else {
    attempt = newAttempt();
    saveAttempt();
    byId('results').hidden = true;
    byId('exam').hidden = false;
    byId('finish').hidden = false;
    showQuestion(true);
    updateClock();
  }
});

saveAttempt();
if (attempt.finishedAt !== null) showResults();
else showQuestion();
updateClock();
setInterval(updateClock, 1000);
