const en=require('../resources/client/i18n/en.json');
let localeProvider=()=> 'ru';
function setLocaleProvider(provider){localeProvider=provider}
function language(){return localeProvider()==='en'?'en':'ru'}
function t(key,values=[]){if(typeof key!=='string')return key;const text=language()==='en'?(en[key]??key):key;return text.replace(/\{(\d+)\}/g,(match,index)=>values[index]===undefined?match:String(values[index]))}
module.exports={t,setLocaleProvider,language};
