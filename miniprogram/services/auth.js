const api = require('./api');

let currentUser = null;
let pending = null;

function ensureLogin(force) {
  if (!force && currentUser) {
    return Promise.resolve(currentUser);
  }
  if (pending) {
    return pending;
  }
  pending = api
    .login()
    .then(function (user) {
      currentUser = user;
      pending = null;
      return user;
    })
    .catch(function (err) {
      pending = null;
      throw err;
    });
  return pending;
}

function getUser() {
  return currentUser;
}

function setUser(user) {
  currentUser = user;
}

function logout() {
  currentUser = null;
  return api.logout();
}

module.exports = {
  ensureLogin: ensureLogin,
  getUser: getUser,
  setUser: setUser,
  logout: logout
};
