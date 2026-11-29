// Lets the app import the web app's framework-free helpers (money, splits, dates, group status)
// from ../frontend/src through the "@web/*" alias in tsconfig.json, so both apps share one tested copy.
const path = require('path')
const { getDefaultConfig } = require('expo/metro-config')

const config = getDefaultConfig(__dirname)
config.watchFolders = [path.resolve(__dirname, '../frontend/src')]

module.exports = config
