import en from '../resources/client/i18n/en.json' with {type:'json'}
let language='ru'
export function setLanguage(value){language=value==='en'?'en':'ru';if(typeof document!=='undefined')document.documentElement.lang=language}
export function locale(){return language==='en'?'en-US':'ru-RU'}
export function t(key,values=[]){if(typeof key!=='string')return key;return(language==='en'?(en[key]??key):key).replace(/\{(\d+)\}/g,(match,index)=>values[index]===undefined?match:String(values[index]))}
export async function changeLanguage(value){await window.apex.saveSettings({appearance:{language:value}});window.location.reload()}
