const mineflayer = require('mineflayer');

function parseArgs() {
  const args = process.argv.slice(2);
  const options = {
    host: '127.0.0.1',
    port: 25565,
    count: 30,
    delayMs: 166, // 30 bots across ~5 seconds
    nameTemplate: 'Bot_{n}'
  };

  for (let i = 0; i < args.length; i++) {
    const arg = args[i];
    if (arg === '--host' && args[i + 1]) options.host = args[++i];
    else if (arg === '--port' && args[i + 1]) options.port = parseInt(args[++i], 10);
    else if (arg === '--count' && args[i + 1]) options.count = parseInt(args[++i], 10);
    else if (arg === '--delay' && args[i + 1]) options.delayMs = parseInt(args[++i], 10);
    else if (arg === '--name' && args[i + 1]) options.nameTemplate = args[++i];
  }

  return options;
}

const config = parseArgs();
console.log(`[botsim] Starting bot simulation against ${config.host}:${config.port}`);
console.log(`[botsim] Spawning ${config.count} bots with template '${config.nameTemplate}' (${config.delayMs}ms delay)...`);

const stats = {
  attempted: 0,
  connected: 0,
  kicked: 0,
  errors: 0,
  kickReasons: new Map()
};

function sleep(ms) {
  return new Promise(resolve => setTimeout(resolve, ms));
}

function spawnBot(index) {
  return new Promise(resolve => {
    const username = config.nameTemplate.replace('{n}', String(index));
    stats.attempted++;

    let bot;
    let finished = false;

    const finish = () => {
      if (!finished) {
        finished = true;
        try {
          if (bot) bot.quit();
        } catch (_) {}
        resolve();
      }
    };

    try {
      bot = mineflayer.createBot({
        host: config.host,
        port: config.port,
        username: username,
        auth: 'offline',
        checkTimeoutInterval: 10000
      });
    } catch (err) {
      stats.errors++;
      console.error(`[botsim] ${username} failed to initialize: ${err.message}`);
      return finish();
    }

    bot.once('spawn', () => {
      stats.connected++;
      console.log(`[botsim] [+] ${username} connected successfully.`);
      // Keep connected briefly then disconnect
      setTimeout(finish, 3000);
    });

    bot.once('kicked', (reason) => {
      stats.kicked++;
      const reasonStr = typeof reason === 'object' ? JSON.stringify(reason) : String(reason);
      console.log(`[botsim] [x] ${username} was KICKED: ${reasonStr}`);
      const count = stats.kickReasons.get(reasonStr) || 0;
      stats.kickReasons.set(reasonStr, count + 1);
      finish();
    });

    bot.once('error', (err) => {
      stats.errors++;
      console.log(`[botsim] [!] ${username} error: ${err.message}`);
      finish();
    });

    bot.once('end', () => {
      finish();
    });

    // Safety timeout per bot (15 seconds)
    setTimeout(() => {
      if (!finished) {
        console.log(`[botsim] [?] ${username} timed out.`);
        finish();
      }
    }, 15000);
  });
}

async function run() {
  const promises = [];
  for (let i = 1; i <= config.count; i++) {
    promises.push(spawnBot(i));
    if (i < config.count && config.delayMs > 0) {
      await sleep(config.delayMs);
    }
  }

  await Promise.all(promises);

  console.log('\n================== BOTSIM SUMMARY ==================');
  console.log(`Total Spawn Attempts: ${stats.attempted}`);
  console.log(`Connected (Spawned): ${stats.connected}`);
  console.log(`Kicked / Disallowed: ${stats.kicked}`);
  console.log(`Errors / Unreachable: ${stats.errors}`);
  if (stats.kickReasons.size > 0) {
    console.log('Kick Reasons:');
    for (const [reason, count] of stats.kickReasons.entries()) {
      console.log(`  - (${count}x) ${reason}`);
    }
  }
  console.log('====================================================\n');
}

run().catch(err => {
  console.error('[botsim] Fatal simulation error:', err);
  process.exit(1);
});
