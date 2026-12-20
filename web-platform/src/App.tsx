import { useEffect, useMemo, useRef, useState } from 'react';
import { createChart, CandlestickSeries } from 'lightweight-charts';
import { Activity, ArrowDownRight, ArrowUpRight, Bell, CandlestickChart, ChevronDown, CircleHelp, Crosshair, Gauge, LayoutDashboard, Menu, Search, Settings2, ShieldCheck, SlidersHorizontal, Sparkles, Target, Zap } from 'lucide-react';

type Strategy = { id: string; name: string; group: string; detail: string; tags: string[]; score: string; };
const strategies: Strategy[] = [
  { id: 'hybrid', name: 'SENSEI Hybrid', group: 'Комплексная', detail: 'Тренд + импульс + свечное подтверждение + уровни.', tags: ['EMA', 'RSI', 'Price Action'], score: 'Комбинация' },
  { id: 'trend', name: 'EMA Trend Rider', group: 'Трендовая', detail: 'Определяет направление и ищет аккуратный откат к средней.', tags: ['EMA 9/21', 'ATR'], score: 'Тренд' },
  { id: 'reversal', name: 'RSI Reversal', group: 'Разворотная', detail: 'Ищет истощение движения и подтверждение возврата импульса.', tags: ['RSI', 'Divergence'], score: 'Разворот' },
  { id: 'levels', name: 'S/R Reaction', group: 'Уровни', detail: 'Реакция цены на локальные поддержки и сопротивления.', tags: ['Support', 'Resistance'], score: 'Уровни' },
  { id: 'breakout', name: 'Bollinger Breakout', group: 'Пробойная', detail: 'Сжатие волатильности и подтверждённый выход из диапазона.', tags: ['Bollinger', 'Volume'], score: 'Пробой' },
  { id: 'price', name: 'Pure Price Action', group: 'Свечной анализ', detail: 'Поглощение, пин-бары, структура максимумов и минимумов.', tags: ['Engulfing', 'Pin bar'], score: 'Свечи' },
];
const demo = Array.from({ length: 64 }, (_, i) => {
  const base = 1.084 + Math.sin(i / 5) * 0.0015 + i * 0.000018;
  const open = base + Math.sin(i * 1.7) * 0.00028;
  const close = base + Math.cos(i * 1.13) * 0.00034;
  return { time: (Date.UTC(2026, 11, 19, 8, 0) / 1000 + i * 300) as any, open, high: Math.max(open, close) + 0.00022, low: Math.min(open, close) - 0.0002, close };
});

function ChartPanel({ timeframe }: { timeframe: string }) {
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!ref.current) return;
    const chart = createChart(ref.current, {
      width: ref.current.clientWidth, height: 260,
      layout: { background: { color: '#10131d' }, textColor: '#7f879b', fontFamily: 'Inter, system-ui, sans-serif' },
      grid: { vertLines: { color: '#1b2030' }, horzLines: { color: '#1b2030' } },
      rightPriceScale: { borderColor: '#242a3b' }, timeScale: { borderColor: '#242a3b', timeVisible: true, secondsVisible: false },
      crosshair: { vertLine: { color: '#8b5cf6', labelBackgroundColor: '#7046d8' }, horzLine: { color: '#8b5cf6', labelBackgroundColor: '#7046d8' } },
    });
    const candles = chart.addSeries(CandlestickSeries, { upColor: '#27d7a1', downColor: '#ff647c', borderUpColor: '#27d7a1', borderDownColor: '#ff647c', wickUpColor: '#27d7a1', wickDownColor: '#ff647c' });
    candles.setData(demo);
    chart.timeScale().fitContent();
    const observer = new ResizeObserver(entries => { for (const entry of entries) chart.applyOptions({ width: entry.contentRect.width }); });
    observer.observe(ref.current);
    return () => { observer.disconnect(); chart.remove(); };
  }, [timeframe]);
  return <div className="chart-wrap"><div ref={ref} className="chart-canvas" /><div className="chart-watermark">SENSEI <span>DEMO</span></div></div>;
}

export default function App() {
  const [section, setSection] = useState('market');
  const [pair, setPair] = useState('EUR/USD OTC');
  const [timeframe, setTimeframe] = useState('5m');
  const [activeStrategy, setActiveStrategy] = useState('hybrid');
  const [filter, setFilter] = useState('Все');
  const [scan, setScan] = useState(false);
  const selected = useMemo(() => strategies.find(s => s.id === activeStrategy)!, [activeStrategy]);
  const nav = [{ id: 'market', label: 'Рынок', icon: CandlestickChart }, { id: 'strategies', label: 'Стратегии', icon: Sparkles }, { id: 'scanner', label: 'Сканер', icon: Crosshair }, { id: 'stats', label: 'Статистика', icon: Activity }, { id: 'profile', label: 'Профиль', icon: Settings2 }];
  const filters = ['Все', 'Трендовые', 'Разворотные', 'Уровни', 'Свечные'];
  const filtered = strategies.filter(s => filter === 'Все' || (filter === 'Трендовые' && s.group === 'Трендовая') || (filter === 'Разворотные' && s.group === 'Разворотная') || (filter === 'Уровни' && s.group === 'Уровни') || (filter === 'Свечные' && s.group === 'Свечной анализ'));
  return <div className="app-shell">
    <aside className="sidebar">
      <div className="brand"><div className="brand-mark">S</div><div><b>SENSEI</b><small>MARKET INTELLIGENCE</small></div></div>
      <div className="side-label">ПЛАТФОРМА</div>
      {nav.map(n => <button key={n.id} className={section === n.id ? 'nav-item active' : 'nav-item'} onClick={() => setSection(n.id)}><n.icon size={18}/>{n.label}</button>)}
      <div className="sidebar-bottom"><div className="status-dot"/><span>Терминал готов</span><small>v0.1.0</small></div>
    </aside>
    <main className="main">
      <header className="topbar"><button className="mobile-menu" aria-label="Меню"><Menu/></button><div className="crumb">Платформа <span>/</span> <b>{nav.find(n => n.id === section)?.label}</b></div><div className="top-actions"><div className="feed-pill"><i/> Источник данных не подключён</div><button className="icon-btn" aria-label="Поиск"><Search size={18}/></button><button className="icon-btn" aria-label="Уведомления"><Bell size={18}/></button><div className="avatar">S</div></div></header>
      <div className="content">
        <section className="welcome"><div><div className="eyebrow"><span className="eyebrow-line"/> YOUR EDGE STARTS HERE</div><h1>Рынок под <em>контролем.</em></h1><p>Анализируй OTC, тестируй стратегии и принимай решения на основе данных.</p></div><div className="welcome-chip"><ShieldCheck size={16}/> Аналитический режим</div></section>
        {section === 'market' && <>
          <div className="market-layout">
            <section className="panel chart-panel">
              <div className="panel-head"><div className="pair-select"><div className="pair-icon">€</div><div><b>{pair}</b><small>OTC · DEMO PREVIEW</small></div><ChevronDown size={16}/></div><div className="timeframes">{['1m','3m','5m','15m'].map(t => <button key={t} onClick={() => setTimeframe(t)} className={timeframe === t ? 'selected' : ''}>{t}</button>)}</div><button className="icon-btn chart-tool"><SlidersHorizontal size={17}/></button></div>
              <div className="chart-price-row"><div><strong>График инструмента</strong><small>Иллюстративные данные · не реальные котировки</small></div><span className="demo-tag">DEMO DATA</span></div>
              <ChartPanel timeframe={timeframe}/>
              <div className="chart-foot"><span><i className="legend-up"/> Рост</span><span><i className="legend-down"/> Снижение</span><span className="utc">Время графика: UTC</span></div>
            </section>
            <section className="panel signal-panel"><div className="panel-title"><div><span className="eyebrow">AI MARKET VIEW</span><h3>Решение SENSEI</h3></div><span className="live-tag">ОЖИДАНИЕ</span></div><div className="signal-empty"><div className="signal-orbit"><Target size={28}/></div><b>Нет подтверждённого сигнала</b><p>Подключим реальный OTC-поток — и здесь появятся направление, условия входа и расчёт экспирации.</p></div><div className="signal-meta"><div><span>Стратегия</span><b>{selected.name}</b></div><div><span>Экспирация</span><b>Рассчитывается</b></div><div><span>Таймфрейм</span><b>{timeframe}</b></div></div></section>
          </div>
          <section className="panel strategy-feature"><div className="feature-icon"><Sparkles size={20}/></div><div className="feature-copy"><span className="eyebrow">ACTIVE STRATEGY</span><h3>{selected.name}</h3><p>{selected.detail}</p><div className="tag-row">{selected.tags.map(t => <span key={t}>{t}</span>)}</div></div><button className="outline-btn" onClick={() => setSection('strategies')}>Выбрать стратегию <ArrowUpRight size={15}/></button></section>
        </>}
        {section === 'strategies' && <><div className="section-heading"><div><h2>Библиотека стратегий</h2><p>Выбирай логику анализа и настраивай её под свой стиль.</p></div><span className="count-pill">{strategies.length} стратегий</span></div><div className="filter-row">{filters.map(f => <button key={f} onClick={() => setFilter(f)} className={filter === f ? 'filter active-filter' : 'filter'}>{f}</button>)}</div><div className="strategy-grid">{filtered.map((s, i) => <button key={s.id} className={activeStrategy === s.id ? 'strategy-card chosen' : 'strategy-card'} onClick={() => setActiveStrategy(s.id)}><div className="strategy-card-top"><div className="strategy-number">{String(i + 1).padStart(2,'0')}</div><span className="strategy-type">{s.group}</span></div><h3>{s.name}</h3><p>{s.detail}</p><div className="tag-row">{s.tags.map(t => <span key={t}>{t}</span>)}</div><div className="strategy-card-bottom"><span>{activeStrategy === s.id ? 'Выбрана' : 'Выбрать для анализа'}</span><ArrowUpRight size={16}/></div></button>)}</div><div className="notice"><CircleHelp size={17}/><span>Стратегии пока являются конфигурируемыми шаблонами. Результаты и точность будут отображаться только после тестирования на реальных исторических OTC-данных.</span></div></>}
        {section === 'scanner' && <><div className="section-heading"><div><h2>Рыночный сканер</h2><p>Поиск совпадений по инструментам и выбранным стратегиям.</p></div></div><section className="panel scanner-panel"><div className="scanner-visual"><div className="scanner-rings"><Crosshair size={34}/></div><h3>{scan ? 'Сканер ожидает подключение данных' : 'Найди свою ситуацию на рынке'}</h3><p>Сканирование станет доступно после подключения достоверного OTC-потока. Мы не будем генерировать фиктивные сигналы.</p><button className="primary-btn" onClick={() => setScan(true)}><Zap size={17}/> {scan ? 'Источник данных не подключён' : 'Запустить сканер'}</button></div></section></>}
        {section === 'stats' && <><div className="section-heading"><div><h2>Статистика стратегий</h2><p>Прозрачные результаты тестирования без нарисованных процентов.</p></div></div><div className="stats-grid">{[['Сигналы','—','После подключения'],['Винрейт','—','Нужна выборка'],['Profit factor','—','Backtest'],['Макс. просадка','—','Backtest']].map(([a,b,c]) => <div className="panel stat-card" key={a}><span>{a}</span><strong>{b}</strong><small>{c}</small></div>)}</div><div className="panel empty-table"><Activity size={25}/><b>История пока пуста</b><p>После запуска тестирования здесь появятся сделки, исходы, выборка и период проверки.</p></div></>}
        {section === 'profile' && <><div className="section-heading"><div><h2>Панель управления</h2><p>Основные настройки платформы и доступы администратора.</p></div></div><div className="settings-list panel"><div><div className="setting-icon"><ShieldCheck/></div><div><b>Режим платформы</b><small>Аналитика без исполнения сделок</small></div><span className="setting-value">Read only</span></div><div><div className="setting-icon"><Activity/></div><div><b>Поставщик котировок</b><small>Серверный адаптер ещё не подключён</small></div><span className="setting-value warning">Не настроен</span></div><div><div className="setting-icon"><Gauge/></div><div><b>Часовой стандарт</b><small>Свечи и временные метки</small></div><span className="setting-value">UTC</span></div></div></>}
        <footer className="footer"><span>© 2026 SENSEI MARKET</span><span>Built for clarity. Powered by data.</span></footer>
      </div>
    </main>
    <nav className="mobile-nav">{nav.map(n => <button key={n.id} onClick={() => setSection(n.id)} className={section === n.id ? 'mobile-active' : ''}><n.icon size={19}/><span>{n.label}</span></button>)}</nav>
  </div>;
}