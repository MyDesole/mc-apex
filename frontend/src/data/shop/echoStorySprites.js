export const ECHO_STORY_SPRITES = {
  echo: {
    palette: { o: '#394658', s: '#94a8c4', w: '#dbe5ed', h: '#f3f7fb', k: '#182333', e: '#151828', b: '#b99a65', v: '#bca5ef', p: '#c7a6b8' },
    rows: [
      '........................',
      '....oo...oo.............',
      '...owwo.owwo............',
      '...opwo.owpo............',
      '..owhhhhhhwo............',
      '.owhhhhhshhwo...........',
      'owhhkehhshehwo..........',
      'kwhhhhhhhhhswo..........',
      '.oswhhhhhhsswo..........',
      '..oswwhhhwswwo..........',
      '...ovbvbvbvbvo..........',
      '....owhhhhwwso..........',
      '....owhhhhhwwso.........',
      '....owhhhhhwwwso....ooo.',
      '...owwhhhhwwwsswo..owwk.',
      '...owhhhhwwwssswwoowwk..',
      '...owwhwwwwsssswwwwwk...',
      '....osswsssssswwwwso....',
      '....owwoooowwwoooo......',
      '.....oo.....oo..........',
    ],
  },
}

ECHO_STORY_SPRITES.echo_free = { ...ECHO_STORY_SPRITES.echo, rows: ECHO_STORY_SPRITES.echo.rows.map((row, i) => i === 10 ? '...owwwwwwwwwo..........' : row) }
