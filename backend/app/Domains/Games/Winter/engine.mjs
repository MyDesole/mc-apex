import { fresh, replay } from '../../../../../frontend/src/game/winter/rules.mjs'
let input=''
for await (const chunk of process.stdin) input+=chunk
const data=JSON.parse(input)
process.stdout.write(JSON.stringify(data.state ? replay(data.state,data.inputs) : fresh(data.upgrades || {})))
